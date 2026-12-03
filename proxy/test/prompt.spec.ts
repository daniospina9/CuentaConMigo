import { describe, it, expect } from "vitest";
import { buildPrompt } from "../src/prompt";
import type { ParseRequest } from "../src/validation";

// Hand-written from TransactionPromptBuilder.kt (Spanish text is part of the contract with the model).
const HEAD = [
	"Eres un asistente de finanzas personales colombiano. Extrae los datos de la transacción del texto de voz.",
	"Responde ÚNICAMENTE con JSON válido usando exactamente este formato:",
	'{"type":"INCOME|EXPENSE|TRANSFER","depositAccount":"nombre","toDepositAccount":"nombre o null","destinationAccount":"nombre o null","amount":123456,"description":"texto o null"}',
	"",
	"Tipos posibles:",
	'- "INCOME": entra dinero a una cuenta de depósito (ej: "recibí sueldo en Bancolombia")',
	'- "EXPENSE": sale dinero de una cuenta de depósito hacia una categoría de gasto (ej: "gasté en mercado")',
	'- "TRANSFER": se mueve dinero entre dos cuentas de depósito (ej: "pasé plata de Bancolombia a Nequi", "transferí de efectivo a Davivienda")',
	"",
	"Reglas por tipo:",
	"- INCOME  → depositAccount: cuenta que recibe | toDepositAccount: null | destinationAccount: null",
	"- EXPENSE → depositAccount: cuenta que paga   | toDepositAccount: null | destinationAccount: categoría de gasto",
	"- TRANSFER→ depositAccount: cuenta origen     | toDepositAccount: cuenta destino | destinationAccount: null",
	"",
].join("\n");

const expected = (hint: string) =>
	`${HEAD}\n` +
	"Cuentas de depósito disponibles: Bancolombia, Nequi\n" +
	"Cuentas de destino/categorías disponibles: Comida, Transporte\n" +
	`${hint}\n` +
	"\n" +
	"Transcripción: gasté veinte mil en almuerzo";

const base: ParseRequest = {
	transcript: "gasté veinte mil en almuerzo",
	depositAccounts: ["Bancolombia", "Nequi"],
	destinationAccounts: ["Comida", "Transporte"],
};

describe("buildPrompt", () => {
	it("matches the original prompt exactly when there is no partial", () => {
		expect(buildPrompt(base)).toBe(expected(""));
	});

	it("includes every known field, in order, with the amount in pesos", () => {
		const prompt = buildPrompt({
			...base,
			partial: {
				type: "TRANSFER",
				depositAccount: "Bancolombia",
				toDepositAccount: "Nequi",
				destinationAccount: "Comida",
				amount: 20000,
			},
		});
		expect(prompt).toBe(
			expected(
				"Datos ya conocidos: tipo=TRANSFER, cuentaOrigen=Bancolombia, cuentaDestino=Nequi, categoría=Comida, monto=20000",
			),
		);
	});

	it("includes only the fields that are present", () => {
		const prompt = buildPrompt({ ...base, partial: { type: "EXPENSE", amount: 1500 } });
		expect(prompt).toBe(expected("Datos ya conocidos: tipo=EXPENSE, monto=1500"));
	});

	it("emits no hint for an empty partial", () => {
		expect(buildPrompt({ ...base, partial: {} })).toBe(expected(""));
	});
});
