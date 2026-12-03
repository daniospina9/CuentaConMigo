/**
 * HTTP layer of the Worker: routing, request checks and error responses.
 *
 * The transaction parser is injected (Deps) so this layer can be tested
 * without calling the AI provider.
 */
import { UpstreamError, UpstreamRateLimitError } from "./openrouter";
import type { ParsedTransaction } from "./transaction";
import { validateParseRequest, type ParseRequest } from "./validation";

/** Generous upper bound for a valid body: 500-char transcript + 100 account names. */
export const MAX_BODY_BYTES = 32 * 1024;

export interface Deps {
	parseTransaction(request: ParseRequest): Promise<ParsedTransaction>;
}

export type ErrorCode =
	| "NOT_FOUND"
	| "METHOD_NOT_ALLOWED"
	| "UNSUPPORTED_MEDIA_TYPE"
	| "PAYLOAD_TOO_LARGE"
	| "INVALID_JSON"
	| "INVALID_REQUEST"
	| "RATE_LIMITED"
	| "UPSTREAM_ERROR"
	| "INTERNAL_ERROR";

export function jsonResponse(body: unknown, status = 200, headers: HeadersInit = {}): Response {
	return new Response(JSON.stringify(body), {
		status,
		headers: { "Content-Type": "application/json; charset=utf-8", ...headers },
	});
}

export function errorResponse(status: number, code: ErrorCode, message: string, headers: HeadersInit = {}): Response {
	return jsonResponse({ error: { code, message } }, status, headers);
}

const isJsonContentType = (request: Request) =>
	(request.headers.get("Content-Type") ?? "").split(";")[0].trim().toLowerCase() === "application/json";

/**
 * Reads the body as a stream and stops as soon as it passes the limit, so an
 * oversized or endless body is never fully buffered. A declared Content-Length
 * over the limit is rejected up front; the header alone is never trusted.
 */
async function readBodyWithinLimit(request: Request): Promise<string | null> {
	const declared = Number(request.headers.get("Content-Length"));
	if (Number.isFinite(declared) && declared > MAX_BODY_BYTES) return null;
	if (request.body === null) return "";

	const reader = request.body.getReader();
	const chunks: Uint8Array[] = [];
	let total = 0;
	while (true) {
		const { done, value } = await reader.read();
		if (done) break;
		total += value.byteLength;
		if (total > MAX_BODY_BYTES) {
			await reader.cancel();
			return null;
		}
		chunks.push(value);
	}

	const bytes = new Uint8Array(total);
	let offset = 0;
	for (const chunk of chunks) {
		bytes.set(chunk, offset);
		offset += chunk.byteLength;
	}
	return new TextDecoder().decode(bytes);
}

export async function handleRequest(request: Request, deps: Deps): Promise<Response> {
	try {
		return await route(request, deps);
	} catch (e) {
		// Any unexpected failure (aborted body, parser error...) still honours the JSON
		// error contract. The real cause goes to the Cloudflare logs, never to the client.
		if (e instanceof UpstreamRateLimitError) {
			console.error("Upstream rate limited", e.message);
			return errorResponse(429, "RATE_LIMITED", "Too many requests, try again later");
		}
		if (e instanceof UpstreamError) {
			console.error("Upstream error", e.message);
			return errorResponse(502, "UPSTREAM_ERROR", "AI provider failed");
		}
		console.error("Unhandled error", e);
		return errorResponse(500, "INTERNAL_ERROR", "Unexpected error");
	}
}

async function route(request: Request, deps: Deps): Promise<Response> {
	const url = new URL(request.url);
	if (url.pathname !== "/parse") return errorResponse(404, "NOT_FOUND", "Unknown endpoint");
	if (request.method !== "POST") {
		return errorResponse(405, "METHOD_NOT_ALLOWED", "Use POST", { Allow: "POST" });
	}
	if (!isJsonContentType(request)) {
		return errorResponse(415, "UNSUPPORTED_MEDIA_TYPE", "Content-Type must be application/json");
	}

	const text = await readBodyWithinLimit(request);
	if (text === null) return errorResponse(413, "PAYLOAD_TOO_LARGE", `Body exceeds ${MAX_BODY_BYTES} bytes`);

	let body: unknown;
	try {
		body = JSON.parse(text);
	} catch {
		return errorResponse(400, "INVALID_JSON", "Body is not valid JSON");
	}

	const validation = validateParseRequest(body);
	if (!validation.ok) return errorResponse(400, "INVALID_REQUEST", validation.error);

	return jsonResponse(await deps.parseTransaction(validation.value));
}
