/**
 * Builds the model prompt server-side so the app never ships it.
 *
 * Ported verbatim from the Android TransactionPromptBuilder (Spanish text included),
 * with one deliberate change: the amount hint is in pesos, as received in the contract.
 */
import type { ParseRequest, PartialTransaction } from "./validation";

const INSTRUCTIONS = `Eres un asistente de finanzas personales colombiano. Extrae los datos de la transacción del texto de voz.
Responde ÚNICAMENTE con JSON válido usando exactamente este formato:
{"type":"INCOME|EXPENSE|TRANSFER","depositAccount":"nombre","toDepositAccount":"nombre o null","destinationAccount":"nombre o null","amount":123456,"description":"texto o null"}

Tipos posibles:
- "INCOME": entra dinero a una cuenta de depósito (ej: "recibí sueldo en Bancolombia")
- "EXPENSE": sale dinero de una cuenta de depósito hacia una categoría de gasto (ej: "gasté en mercado")
- "TRANSFER": se mueve dinero entre dos cuentas de depósito (ej: "pasé plata de Bancolombia a Nequi", "transferí de efectivo a Davivienda")

Reglas por tipo:
- INCOME  → depositAccount: cuenta que recibe | toDepositAccount: null | destinationAccount: null
- EXPENSE → depositAccount: cuenta que paga   | toDepositAccount: null | destinationAccount: categoría de gasto
- TRANSFER→ depositAccount: cuenta origen     | toDepositAccount: cuenta destino | destinationAccount: null
`;

function buildPartialHint(partial: PartialTransaction): string {
	const parts: string[] = [];
	if (partial.type !== undefined) parts.push(`tipo=${partial.type}`);
	if (partial.depositAccount !== undefined) parts.push(`cuentaOrigen=${partial.depositAccount}`);
	if (partial.toDepositAccount !== undefined) parts.push(`cuentaDestino=${partial.toDepositAccount}`);
	if (partial.destinationAccount !== undefined) parts.push(`categoría=${partial.destinationAccount}`);
	if (partial.amount !== undefined) parts.push(`monto=${partial.amount}`);
	return parts.length === 0 ? "" : `Datos ya conocidos: ${parts.join(", ")}`;
}

export function buildPrompt(request: ParseRequest): string {
	const hint = request.partial ? buildPartialHint(request.partial) : "";
	return (
		`${INSTRUCTIONS}\n` +
		`Cuentas de depósito disponibles: ${request.depositAccounts.join(", ")}\n` +
		`Cuentas de destino/categorías disponibles: ${request.destinationAccounts.join(", ")}\n` +
		`${hint}\n\n` +
		`Transcripción: ${request.transcript}`
	);
}
