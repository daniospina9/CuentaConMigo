import { describe, it, expect } from "vitest";
import { createOpenRouterClient, UpstreamError, UpstreamRateLimitError } from "../src/openrouter";

type Call = { url: string; init: RequestInit };

const fakeFetch = (respond: () => Response | Promise<Response>) => {
	const calls: Call[] = [];
	const fetchFn = (async (url: string, init: RequestInit) => {
		calls.push({ url, init });
		return respond();
	}) as unknown as typeof fetch;
	return { fetchFn, calls };
};

const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });
const ok = (content: unknown) => json({ choices: [{ message: { content } }] });

const clientWith = (respond: () => Response | Promise<Response>) => {
	const { fetchFn, calls } = fakeFetch(respond);
	return { client: createOpenRouterClient({ apiKey: "sk-test", model: "some/model", fetchFn }), calls };
};

describe("createOpenRouterClient", () => {
	it("sends the expected request and returns the content", async () => {
		const { client, calls } = clientWith(() => ok("hello"));

		expect(await client.complete("my prompt")).toBe("hello");

		expect(calls).toHaveLength(1);
		expect(calls[0].url).toBe("https://openrouter.ai/api/v1/chat/completions");
		expect(calls[0].init.method).toBe("POST");
		expect(calls[0].init.headers).toEqual({
			Authorization: "Bearer sk-test",
			"Content-Type": "application/json",
			"X-Title": "CuentaConMigo",
		});
		expect(JSON.parse(calls[0].init.body as string)).toEqual({
			model: "some/model",
			messages: [{ role: "user", content: "my prompt" }],
			max_tokens: 300,
			reasoning: { enabled: false },
		});
	});

	it("maps HTTP 429 to UpstreamRateLimitError", async () => {
		const { client } = clientWith(() => json({}, 429));
		await expect(client.complete("p")).rejects.toBeInstanceOf(UpstreamRateLimitError);
	});

	it("maps error.code 429 inside a 200 body to UpstreamRateLimitError", async () => {
		const { client } = clientWith(() => json({ error: { code: 429, message: "slow down" } }));
		await expect(client.complete("p")).rejects.toBeInstanceOf(UpstreamRateLimitError);
	});

	it("maps other non-2xx statuses to UpstreamError", async () => {
		const { client } = clientWith(() => json({}, 500));
		const error = await client.complete("p").catch((e) => e);
		expect(error).toBeInstanceOf(UpstreamError);
		expect(error).not.toBeInstanceOf(UpstreamRateLimitError);
	});

	it("maps an error body to UpstreamError", async () => {
		const { client } = clientWith(() => json({ error: { code: 400, message: "bad" } }));
		const error = await client.complete("p").catch((e) => e);
		expect(error).toBeInstanceOf(UpstreamError);
		expect(error).not.toBeInstanceOf(UpstreamRateLimitError);
	});

	it("maps a network failure to UpstreamError", async () => {
		const { client } = clientWith(() => Promise.reject(new TypeError("network down")));
		await expect(client.complete("p")).rejects.toBeInstanceOf(UpstreamError);
	});

	it("maps malformed JSON to UpstreamError", async () => {
		const { client } = clientWith(() => new Response("not json", { status: 200 }));
		await expect(client.complete("p")).rejects.toBeInstanceOf(UpstreamError);
	});

	it.each([
		["no choices", {}],
		["empty choices", { choices: [] }],
		["no message", { choices: [{}] }],
		["non-string content", { choices: [{ message: { content: 42 } }] }],
	])("maps %s to UpstreamError", async (_name, body) => {
		const { client } = clientWith(() => json(body));
		await expect(client.complete("p")).rejects.toBeInstanceOf(UpstreamError);
	});

	it("returns an empty string when content is null", async () => {
		const { client } = clientWith(() => ok(null));
		expect(await client.complete("p")).toBe("");
	});

	it("sends an abort signal with the request", async () => {
		const { client, calls } = clientWith(() => ok("hello"));
		await client.complete("p");
		expect(calls[0].init.signal).toBeInstanceOf(AbortSignal);
	});

	it("maps a timeout to UpstreamError", async () => {
		const fetchFn = ((_url: string, init: RequestInit) =>
			new Promise<Response>((_resolve, reject) => {
				init.signal?.addEventListener("abort", () => reject(init.signal?.reason));
			})) as unknown as typeof fetch;
		const client = createOpenRouterClient({ apiKey: "sk-test", model: "m", fetchFn, timeoutMs: 20 });
		await expect(client.complete("p")).rejects.toBeInstanceOf(UpstreamError);
	});

	it("never leaks the API key in error messages", async () => {
		const { client } = clientWith(() => json({}, 500));
		const error = (await client.complete("p").catch((e) => e)) as Error;
		expect(error.message).not.toContain("sk-test");
	});
});
