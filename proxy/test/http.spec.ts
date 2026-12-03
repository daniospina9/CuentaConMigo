import { describe, it, expect } from "vitest";
import { handleRequest, MAX_BODY_BYTES, RATE_LIMIT_RETRY_AFTER_SECONDS, type Deps } from "../src/http";
import { UpstreamError, UpstreamRateLimitError } from "../src/openrouter";
import type { ParsedTransaction } from "../src/transaction";
import type { ParseRequest } from "../src/validation";

const parsed: ParsedTransaction = {
	type: "EXPENSE",
	depositAccount: null,
	toDepositAccount: null,
	destinationAccount: null,
	amount: 20000,
	description: null,
};

const validBody = {
	transcript: "gasté veinte mil en almuerzo",
	depositAccounts: ["Bancolombia"],
	destinationAccounts: ["Comida"],
};

const parseRequest = (body: string, init: RequestInit = {}) =>
	new Request("https://proxy.test/parse", {
		method: "POST",
		headers: { "Content-Type": "application/json" },
		body,
		...init,
	});

const fakeDeps = (overrides: Partial<Deps> = {}): Deps & { calls: ParseRequest[]; keys: string[] } => {
	const calls: ParseRequest[] = [];
	const keys: string[] = [];
	return {
		calls,
		keys,
		isAllowed: async (key) => {
			keys.push(key);
			return true;
		},
		parseTransaction: async (req) => {
			calls.push(req);
			return parsed;
		},
		...overrides,
	};
};

const errorCode = async (response: Response) => ((await response.json()) as { error: { code: string } }).error.code;

describe("handleRequest", () => {
	it("returns the parsed transaction for a valid request", async () => {
		const deps = fakeDeps();
		const response = await handleRequest(parseRequest(JSON.stringify(validBody)), deps);

		expect(response.status).toBe(200);
		expect(response.headers.get("Content-Type")).toContain("application/json");
		expect(await response.json()).toEqual(parsed);
		expect(deps.calls).toEqual([validBody]);
	});

	it("returns 404 for an unknown path", async () => {
		const response = await handleRequest(new Request("https://proxy.test/other", { method: "POST" }), fakeDeps());
		expect(response.status).toBe(404);
		expect(await errorCode(response)).toBe("NOT_FOUND");
	});

	it("returns 405 with an Allow header for a non-POST method", async () => {
		const response = await handleRequest(new Request("https://proxy.test/parse"), fakeDeps());
		expect(response.status).toBe(405);
		expect(response.headers.get("Allow")).toBe("POST");
		expect(await errorCode(response)).toBe("METHOD_NOT_ALLOWED");
	});

	it("returns 415 when the body is not declared as JSON", async () => {
		const response = await handleRequest(
			parseRequest(JSON.stringify(validBody), { headers: { "Content-Type": "text/plain" } }),
			fakeDeps(),
		);
		expect(response.status).toBe(415);
		expect(await errorCode(response)).toBe("UNSUPPORTED_MEDIA_TYPE");
	});

	it("accepts a JSON content type with a charset", async () => {
		const response = await handleRequest(
			parseRequest(JSON.stringify(validBody), { headers: { "Content-Type": "application/json; charset=utf-8" } }),
			fakeDeps(),
		);
		expect(response.status).toBe(200);
	});

	it("returns 413 when the body is too large, without calling the parser", async () => {
		const deps = fakeDeps();
		const response = await handleRequest(parseRequest("x".repeat(MAX_BODY_BYTES + 1)), deps);
		expect(response.status).toBe(413);
		expect(await errorCode(response)).toBe("PAYLOAD_TOO_LARGE");
		expect(deps.calls).toEqual([]);
	});

	it("returns 413 for a streamed body without Content-Length, without reading it all", async () => {
		const deps = fakeDeps();
		let chunksPulled = 0;
		const chunk = new Uint8Array(1024).fill(120); // 1 KB of "x"
		const endless = new ReadableStream<Uint8Array>({
			pull(controller) {
				chunksPulled++;
				controller.enqueue(chunk);
			},
		});

		const response = await handleRequest(parseRequest("", { body: endless }), deps);

		expect(response.status).toBe(413);
		expect(deps.calls).toEqual([]);
		expect(chunksPulled).toBeLessThan(MAX_BODY_BYTES / chunk.length + 5);
	});

	it("measures the limit in bytes, not characters", async () => {
		const multibyte = "é".repeat(MAX_BODY_BYTES / 2 + 1); // fewer chars than the limit, more bytes
		const response = await handleRequest(parseRequest(multibyte), fakeDeps());
		expect(response.status).toBe(413);
	});

	it("returns a JSON 500 when reading the body fails", async () => {
		const broken = new ReadableStream<Uint8Array>({
			pull(controller) {
				controller.error(new Error("client aborted"));
			},
		});
		const response = await handleRequest(parseRequest("", { body: broken }), fakeDeps());

		expect(response.status).toBe(500);
		expect(await errorCode(response)).toBe("INTERNAL_ERROR");
	});

	it("returns 400 for malformed JSON", async () => {
		const response = await handleRequest(parseRequest("{ not json"), fakeDeps());
		expect(response.status).toBe(400);
		expect(await errorCode(response)).toBe("INVALID_JSON");
	});

	it("returns 400 with the reason for an invalid body, without calling the parser", async () => {
		const deps = fakeDeps();
		const response = await handleRequest(parseRequest(JSON.stringify({ ...validBody, transcript: "" })), deps);
		const body = (await response.json()) as { error: { code: string; message: string } };

		expect(response.status).toBe(400);
		expect(body.error.code).toBe("INVALID_REQUEST");
		expect(body.error.message).toContain("transcript");
		expect(deps.calls).toEqual([]);
	});

	it("returns 500 without leaking details when the parser throws", async () => {
		const deps = fakeDeps({
			parseTransaction: async () => {
				throw new Error("secret internal detail");
			},
		});
		const response = await handleRequest(parseRequest(JSON.stringify(validBody)), deps);
		const text = await response.text();

		expect(response.status).toBe(500);
		expect(text).toContain("INTERNAL_ERROR");
		expect(text).not.toContain("secret internal detail");
	});

	it("maps an upstream rate limit to 429 RATE_LIMITED", async () => {
		const deps = fakeDeps({
			parseTransaction: async () => {
				throw new UpstreamRateLimitError("throttled");
			},
		});
		const response = await handleRequest(parseRequest(JSON.stringify(validBody)), deps);

		expect(response.status).toBe(429);
		expect(await errorCode(response)).toBe("RATE_LIMITED");
	});

	it("maps an upstream failure to 502 UPSTREAM_ERROR without leaking details", async () => {
		const deps = fakeDeps({
			parseTransaction: async () => {
				throw new UpstreamError("provider detail");
			},
		});
		const response = await handleRequest(parseRequest(JSON.stringify(validBody)), deps);
		const text = await response.text();

		expect(response.status).toBe(502);
		expect(text).toContain("UPSTREAM_ERROR");
		expect(text).not.toContain("provider detail");
	});

	describe("rate limiting", () => {
		it("answers 429 RATE_LIMITED with Retry-After when blocked, without reading the body or parsing", async () => {
			const deps = fakeDeps({ isAllowed: async () => false });
			const request = parseRequest(JSON.stringify(validBody));
			const response = await handleRequest(request, deps);

			expect(response.status).toBe(429);
			expect(await errorCode(response)).toBe("RATE_LIMITED");
			expect(response.headers.get("Retry-After")).toBe(String(RATE_LIMIT_RETRY_AFTER_SECONDS));
			expect(RATE_LIMIT_RETRY_AFTER_SECONDS).toBe(60);
			expect(request.bodyUsed).toBe(false);
			expect(deps.calls).toEqual([]);
		});

		it("keys the limiter by the CF-Connecting-IP header", async () => {
			const deps = fakeDeps();
			await handleRequest(parseRequest(JSON.stringify(validBody), { headers: { "Content-Type": "application/json", "CF-Connecting-IP": "203.0.113.7" } }), deps);
			expect(deps.keys).toEqual(["203.0.113.7"]);
		});

		it("falls back to the key \"unknown\" without CF-Connecting-IP", async () => {
			const deps = fakeDeps();
			await handleRequest(parseRequest(JSON.stringify(validBody)), deps);
			expect(deps.keys).toEqual(["unknown"]);
		});

		it("does not count 404 or 405 requests", async () => {
			const deps = fakeDeps();
			await handleRequest(new Request("https://proxy.test/other", { method: "POST" }), deps);
			await handleRequest(new Request("https://proxy.test/parse"), deps);
			expect(deps.keys).toEqual([]);
		});

		it("counts requests that fail body validation", async () => {
			const deps = fakeDeps();
			const response = await handleRequest(parseRequest("{}"), deps);
			expect(response.status).toBe(400);
			expect(deps.keys).toHaveLength(1);
		});
	});
});
