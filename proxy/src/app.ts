/**
 * Wires the HTTP layer to the real dependencies (prompt, OpenRouter, response cleaning).
 *
 * Kept apart from index.ts so it can be tested with an injected fetch and no real network.
 */
import { handleRequest, type Deps } from "./http";
import { createOpenRouterClient } from "./openrouter";
import { buildPrompt } from "./prompt";
import { parseModelContent } from "./transaction";

export interface AppEnv {
	OPENROUTER_API_KEY?: string;
	OPENROUTER_MODEL?: string;
}

/** Missing server configuration; surfaces as 500 INTERNAL_ERROR through the generic handler. */
class ConfigError extends Error {}

export async function handle(request: Request, env: AppEnv, fetchFn: typeof fetch = fetch): Promise<Response> {
	const deps: Deps = {
		parseTransaction: async (req) => {
			// Checked here so routing/validation (404/405/400) work even when config is missing.
			const apiKey = env.OPENROUTER_API_KEY?.trim();
			if (!apiKey) {
				console.error("OPENROUTER_API_KEY is not configured");
				throw new ConfigError("Server configuration is incomplete");
			}
			const model = env.OPENROUTER_MODEL?.trim();
			if (!model) {
				console.error("OPENROUTER_MODEL is not configured");
				throw new ConfigError("Server configuration is incomplete");
			}
			const client = createOpenRouterClient({ apiKey, model, fetchFn });
			return parseModelContent(await client.complete(buildPrompt(req)));
		},
	};
	return handleRequest(request, deps);
}
