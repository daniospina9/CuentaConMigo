import { describe, it, expect } from "vitest";
import { MAX_AMOUNT_PESOS, parseModelContent } from "../src/transaction";

const ALL_NULL = {
	type: null,
	depositAccount: null,
	toDepositAccount: null,
	destinationAccount: null,
	amount: null,
	description: null,
};

describe("parseModelContent", () => {
	it("parses plain JSON", () => {
		const content = JSON.stringify({
			type: "TRANSFER",
			depositAccount: "Bancolombia",
			toDepositAccount: "Nequi",
			destinationAccount: null,
			amount: 50000,
			description: "pago",
		});
		expect(parseModelContent(content)).toEqual({
			type: "TRANSFER",
			depositAccount: "Bancolombia",
			toDepositAccount: "Nequi",
			destinationAccount: null,
			amount: 50000,
			description: "pago",
		});
	});

	it("strips ```json fences", () => {
		const result = parseModelContent('```json\n{"type":"EXPENSE","amount":20000}\n```');
		expect(result).toEqual({ ...ALL_NULL, type: "EXPENSE", amount: 20000 });
	});

	it("strips bare ``` fences and surrounding whitespace", () => {
		const result = parseModelContent('  ```\n{"type":"INCOME","depositAccount":"Nequi"}\n```  ');
		expect(result).toEqual({ ...ALL_NULL, type: "INCOME", depositAccount: "Nequi" });
	});

	it("ignores a reasoning block before </think>", () => {
		const content = 'Thinking Process:\n1. Analyze {"type":"INCOME"}...\n</think>\n\n{"type":"EXPENSE","amount":20000}';
		expect(parseModelContent(content)).toEqual({ ...ALL_NULL, type: "EXPENSE", amount: 20000 });
	});

	it("ignores a reasoning block before a fenced answer", () => {
		const content = "<think>hmm</think>\n```json\n{\"type\":\"INCOME\"}\n```";
		expect(parseModelContent(content)).toEqual({ ...ALL_NULL, type: "INCOME" });
	});

	it.each([["garbage"], [""], ["[1,2]"], ['"text"'], ["42"], ["null"]])("returns all nulls for %j", (content) => {
		expect(parseModelContent(content)).toEqual(ALL_NULL);
	});

	it("nulls an invalid type", () => {
		expect(parseModelContent('{"type":"DEBT"}').type).toBeNull();
		expect(parseModelContent('{"type":"expense"}').type).toBeNull();
		expect(parseModelContent('{"type":1}').type).toBeNull();
	});

	it("normalizes string fields", () => {
		const result = parseModelContent(
			JSON.stringify({
				depositAccount: "  Nequi  ",
				toDepositAccount: "null",
				destinationAccount: "   ",
				description: 5,
			}),
		);
		expect(result.depositAccount).toBe("Nequi");
		expect(result.toDepositAccount).toBeNull();
		expect(result.destinationAccount).toBeNull();
		expect(result.description).toBeNull();
	});

	it("treats JSON null and the literal string null as null for description", () => {
		expect(parseModelContent('{"description":null}').description).toBeNull();
		expect(parseModelContent('{"description":"null"}').description).toBeNull();
		expect(parseModelContent('{"description":" almuerzo "}').description).toBe("almuerzo");
	});

	it("accepts a numeric string amount and keeps pesos", () => {
		expect(parseModelContent('{"amount":"20000"}').amount).toBe(20000);
		expect(parseModelContent('{"amount":1500.5}').amount).toBe(1500.5);
	});

	it("bounds and restricts the amount format", () => {
		expect(parseModelContent('{"amount":"1e3"}').amount).toBeNull();
		expect(parseModelContent('{"amount":"0x10"}').amount).toBeNull();
		expect(parseModelContent('{"amount":1e300}').amount).toBeNull();
		expect(parseModelContent(`{"amount":${MAX_AMOUNT_PESOS + 1}}`).amount).toBeNull();
		expect(parseModelContent(`{"amount":${MAX_AMOUNT_PESOS}}`).amount).toBe(MAX_AMOUNT_PESOS);
		expect(parseModelContent('{"amount":"20000.50"}').amount).toBe(20000.5);
		expect(parseModelContent('{"amount":0.5}').amount).toBe(0.5);
	});

	it.each([["0"], ["-5"], ['"abc"'], ['""'], ['"NaN"'], ['"Infinity"'], ["null"], ["true"], ["[]"]])(
		"nulls invalid amount %s",
		(raw) => {
			expect(parseModelContent(`{"amount":${raw}}`).amount).toBeNull();
		},
	);

	it("ignores extra keys", () => {
		const result = parseModelContent('{"type":"INCOME","foo":"bar"}');
		expect(result).toEqual({ ...ALL_NULL, type: "INCOME" });
		expect(Object.keys(result).sort()).toEqual(Object.keys(ALL_NULL).sort());
	});
});
