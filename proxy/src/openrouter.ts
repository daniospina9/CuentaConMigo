/**
 * Minimal OpenRouter chat-completions client.
 *
 * The model is fixed server-side and max_tokens caps the cost of every call.
 * Errors never include the API key, and prompt/response content is never logged.
 */

const ENDPOINT = "https://openrouter.ai/api/v1/chat/completions";
const MAX_TOKENS = 300;
export const TIMEOUT_MS = 15_000;

/** The provider is throttling us (HTTP 429 or error.code 429 in the body). */
export class UpstreamRateLimitError extends Error {}

/** Any other provider failure: bad status, error body, network, or unusable response. */
export class UpstreamError extends Error {}

export interface OpenRouterClient {
	complete(prompt: string): Promise<string>;
}

export interface OpenRouterOptions {
	apiKey: string;
	model: string;
	fetchFn?: typeof fetch;
	timeoutMs?: number;
}

export function createOpenRouterClient({
	apiKey,
	model,
	fetchFn = fetch,
	timeoutMs = TIMEOUT_MS,
}: OpenRouterOptions): OpenRouterClient {
	return {
		async complete(prompt) {
			let response: Response;
			try {
				response = await fetchFn(ENDPOINT, {
					method: "POST",
					headers: {
						Authorization: `Bearer ${apiKey}`,
						"Content-Type": "application/json",
						"X-Title": "CuentaConMigo",
					},
					body: JSON.stringify({
						model,
						messages: [{ role: "user", content: prompt }],
						max_tokens: MAX_TOKENS,
						// Reasoning models otherwise write ~600-800 tokens of "thinking" before the
						// JSON, which breaks parsing and costs ~50x more. Extraction doesn't need it.
						reasoning: { enabled: false },
					}),
					signal: AbortSignal.timeout(timeoutMs),
				});
			} catch {
				throw new UpstreamError("OpenRouter request failed (network)");
			}

			if (response.status === 429) throw new UpstreamRateLimitError("OpenRouter rate limited (HTTP 429)");

			let body: unknown;
			try {
				body = await response.json();
			} catch {
				throw new UpstreamError(`OpenRouter returned invalid JSON (HTTP ${response.status})`);
			}

			const error = (body as { error?: { code?: unknown } } | null)?.error;
			if (error !== undefined && error !== null) {
				if (error.code === 429) throw new UpstreamRateLimitError("OpenRouter rate limited (error.code 429)");
				throw new UpstreamError(`OpenRouter error body (HTTP ${response.status}, code ${String(error.code)})`);
			}
			if (!response.ok) throw new UpstreamError(`OpenRouter returned HTTP ${response.status}`);

			const content = (body as { choices?: { message?: { content?: unknown } }[] } | null)?.choices?.[0]?.message
				?.content;
			// null content (e.g. a refusal or empty completion) is unusable output, not a provider failure.
			if (content === null) return "";
			if (typeof content !== "string") throw new UpstreamError("OpenRouter response has no message content");
			return content;
		},
	};
}
