import { describe, it, expect } from "vitest";
import { handle } from "../src/app";

const request = () =>
	new Request("https://proxy.test/parse", {
		method: "POST",
		headers: { "Content-Type": "application/json" },
		body: JSON.stringify({
			transcript: "gasté veinte mil en almuerzo",
			depositAccounts: ["Bancolombia"],
			destinationAccounts: ["Comida"],
		}),
	});

const recordingFetch = (respond: () => Response) => {
	const calls: { url: string; init: RequestInit }[] = [];
	const fetchFn = (async (url: string, init: RequestInit) => {
		calls.push({ url, init });
		return respond();
	}) as unknown as typeof fetch;
	return { fetchFn, calls };
};

const completion = (content: string) => new Response(JSON.stringify({ choices: [{ message: { content } }] }));

describe("handle", () => {
	it.each([[undefined], [""], ["   "]])("answers 500 without calling OpenRouter when the key is %j", async (key) => {
		const { fetchFn, calls } = recordingFetch(() => completion("{}"));
		const response = await handle(request(), { OPENROUTER_API_KEY: key, OPENROUTER_MODEL: "m/x" }, fetchFn);

		expect(response.status).toBe(500);
		expect(((await response.json()) as { error: { code: string } }).error.code).toBe("INTERNAL_ERROR");
		expect(calls).toEqual([]);
	});

	it.each([[undefined], [""], ["   "]])("answers 500 without calling OpenRouter when the model is %j", async (model) => {
		const { fetchFn, calls } = recordingFetch(() => completion("{}"));
		const response = await handle(request(), { OPENROUTER_API_KEY: "sk-test", OPENROUTER_MODEL: model as string }, fetchFn);

		expect(response.status).toBe(500);
		expect(((await response.json()) as { error: { code: string } }).error.code).toBe("INTERNAL_ERROR");
		expect(calls).toEqual([]);
	});

	it("answers 405 for GET /parse even when the key is missing", async () => {
		const { fetchFn, calls } = recordingFetch(() => completion("{}"));
		const response = await handle(
			new Request("https://proxy.test/parse", { method: "GET" }),
			{ OPENROUTER_MODEL: "m/x" },
			fetchFn,
		);
		expect(response.status).toBe(405);
		expect(calls).toEqual([]);
	});

	it("maps an upstream 429 to 429 RATE_LIMITED", async () => {
		const { fetchFn } = recordingFetch(() => new Response("{}", { status: 429 }));
		const response = await handle(request(), { OPENROUTER_API_KEY: "sk-test", OPENROUTER_MODEL: "m/x" }, fetchFn);
		expect(response.status).toBe(429);
		expect(((await response.json()) as { error: { code: string } }).error.code).toBe("RATE_LIMITED");
	});

	it("builds the prompt, calls OpenRouter with the configured model and returns the cleaned transaction", async () => {
		const { fetchFn, calls } = recordingFetch(() =>
			completion('```json\n{"type":"EXPENSE","depositAccount":"Bancolombia","destinationAccount":"Comida","amount":20000}\n```'),
		);
		const response = await handle(request(), { OPENROUTER_API_KEY: "sk-test", OPENROUTER_MODEL: "m/x" }, fetchFn);

		expect(response.status).toBe(200);
		expect(await response.json()).toEqual({
			type: "EXPENSE",
			depositAccount: "Bancolombia",
			toDepositAccount: null,
			destinationAccount: "Comida",
			amount: 20000,
			description: null,
		});
		expect(calls).toHaveLength(1);
		const body = JSON.parse(calls[0].init.body as string);
		expect(body.model).toBe("m/x");
		expect(body.messages[0].content).toContain("Transcripción: gasté veinte mil en almuerzo");
	});

	it("maps an upstream failure to 502", async () => {
		const { fetchFn } = recordingFetch(() => new Response("{}", { status: 500 }));
		const response = await handle(request(), { OPENROUTER_API_KEY: "sk-test", OPENROUTER_MODEL: "m/x" }, fetchFn);
		expect(response.status).toBe(502);
	});
});
