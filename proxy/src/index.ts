/**
 * CuentaConMigo AI proxy: turns a voice transcript into a structured transaction
 * without shipping the AI provider key inside the Android app.
 *
 * Contract: POST /parse (see src/validation.ts for the request body).
 */
import { handleRequest, type Deps } from "./http";

const deps: Deps = {
	// TEMPORARY: echoes the validated request until the OpenRouter client is added.
	parseTransaction: async (request) => ({ echo: request }),
};

export default {
	async fetch(request): Promise<Response> {
		return handleRequest(request, deps);
	},
} satisfies ExportedHandler<Env>;
