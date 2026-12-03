import { SELF } from "cloudflare:test";
import { describe, it, expect } from "vitest";

// Integration style: the request goes through the real Worker entry point.
describe("Worker entry point", () => {
	it("routes POST /parse through validation", async () => {
		const response = await SELF.fetch("https://proxy.test/parse", {
			method: "POST",
			headers: { "Content-Type": "application/json" },
			body: JSON.stringify({ transcript: "", depositAccounts: ["Nequi"], destinationAccounts: [] }),
		});
		expect(response.status).toBe(400);
	});

	it("answers 404 outside /parse", async () => {
		const response = await SELF.fetch("https://proxy.test/");
		expect(response.status).toBe(404);
	});
});
