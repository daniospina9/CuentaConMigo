/**
 * CuentaConMigo AI proxy: turns a voice transcript into a structured transaction
 * without shipping the AI provider key inside the Android app.
 *
 * Contract: POST /parse (see src/validation.ts for the request body).
 */
import { handle } from "./app";

export default {
	async fetch(request, env): Promise<Response> {
		return handle(request, env);
	},
} satisfies ExportedHandler<Env>;
