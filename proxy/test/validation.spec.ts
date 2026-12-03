import { describe, it, expect } from "vitest";
import { validateParseRequest, LIMITS } from "../src/validation";

const validBody = () => ({
	transcript: "gasté veinte mil en almuerzo",
	depositAccounts: ["Bancolombia", "Efectivo"],
	destinationAccounts: ["Comida", "Transporte"],
});

const expectError = (body: unknown) => {
	const result = validateParseRequest(body);
	expect(result.ok).toBe(false);
};

describe("validateParseRequest", () => {
	describe("accepts", () => {
		it("a minimal valid body", () => {
			const result = validateParseRequest(validBody());
			expect(result).toEqual({ ok: true, value: validBody() });
		});

		it("an empty destinationAccounts list", () => {
			const result = validateParseRequest({ ...validBody(), destinationAccounts: [] });
			expect(result.ok).toBe(true);
		});

		it("a partial transaction and keeps only known fields", () => {
			const result = validateParseRequest({
				...validBody(),
				partial: { type: "EXPENSE", amount: 20000, depositAccount: null, injected: "x" },
			});
			expect(result).toEqual({
				ok: true,
				value: { ...validBody(), partial: { type: "EXPENSE", amount: 20000 } },
			});
		});

		it("trims the transcript and account names", () => {
			const result = validateParseRequest({
				transcript: "  hola  ",
				depositAccounts: [" Nequi "],
				destinationAccounts: [],
			});
			expect(result).toEqual({
				ok: true,
				value: { transcript: "hola", depositAccounts: ["Nequi"], destinationAccounts: [] },
			});
		});
	});

	describe("rejects", () => {
		it("a non-object body", () => {
			expectError(null);
			expectError("texto");
			expectError([validBody()]);
		});

		it("a missing or blank transcript", () => {
			expectError({ ...validBody(), transcript: undefined });
			expectError({ ...validBody(), transcript: "   " });
			expectError({ ...validBody(), transcript: 123 });
		});

		it("a transcript over the length limit", () => {
			expectError({ ...validBody(), transcript: "a".repeat(LIMITS.transcriptMaxLength + 1) });
		});

		it("an empty or missing depositAccounts list", () => {
			expectError({ ...validBody(), depositAccounts: [] });
			expectError({ ...validBody(), depositAccounts: undefined });
		});

		it("account lists over the size limit", () => {
			const tooMany = Array.from({ length: LIMITS.maxAccounts + 1 }, (_, i) => `Cuenta ${i}`);
			expectError({ ...validBody(), depositAccounts: tooMany });
			expectError({ ...validBody(), destinationAccounts: tooMany });
		});

		it("invalid account names", () => {
			expectError({ ...validBody(), depositAccounts: ["Nequi", 42] });
			expectError({ ...validBody(), destinationAccounts: [""] });
			expectError({ ...validBody(), depositAccounts: ["a".repeat(LIMITS.accountNameMaxLength + 1)] });
		});

		it("an invalid partial", () => {
			expectError({ ...validBody(), partial: "EXPENSE" });
			expectError({ ...validBody(), partial: { type: "LOAN" } });
			expectError({ ...validBody(), partial: { amount: -5 } });
			expectError({ ...validBody(), partial: { amount: "20000" } });
			expectError({ ...validBody(), partial: { depositAccount: "a".repeat(LIMITS.accountNameMaxLength + 1) } });
		});
	});
});
