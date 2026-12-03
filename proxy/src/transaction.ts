/**
 * Turns the raw model output into the transaction returned to the app.
 *
 * Ported from OpenRouterTransactionParser.parseJson. Unusable output is not an error:
 * it yields an all-null result and the app asks the user for the missing fields.
 * Amounts stay in pesos (the contract is pesos in both directions).
 */
import { TRANSACTION_TYPES, type TransactionType } from "./validation";

export interface ParsedTransaction {
	type: TransactionType | null;
	depositAccount: string | null;
	toDepositAccount: string | null;
	destinationAccount: string | null;
	amount: number | null;
	description: string | null;
}

const EMPTY: ParsedTransaction = {
	type: null,
	depositAccount: null,
	toDepositAccount: null,
	destinationAccount: null,
	amount: null,
	description: null,
};

const THINK_END = "</think>";

/**
 * Drops any reasoning the model wrote before its answer (everything up to the last </think>),
 * then removes a leading ```json / ``` fence and a trailing ``` fence.
 */
function stripFences(content: string): string {
	const thinkEnd = content.lastIndexOf(THINK_END);
	let text = (thinkEnd >= 0 ? content.slice(thinkEnd + THINK_END.length) : content).trim();
	if (text.startsWith("```json")) text = text.slice("```json".length);
	else if (text.startsWith("```")) text = text.slice(3);
	if (text.endsWith("```")) text = text.slice(0, -3);
	return text.trim();
}

function cleanString(value: unknown): string | null {
	if (typeof value !== "string") return null;
	const text = value.trim();
	return text === "" || text === "null" ? null : text;
}

/** Upper sanity bound for an amount: one trillion COP. */
export const MAX_AMOUNT_PESOS = 1_000_000_000_000;

const PLAIN_AMOUNT = /^\d+(\.\d{1,2})?$/;

function cleanAmount(value: unknown): number | null {
	let amount = NaN;
	if (typeof value === "number") amount = value;
	else if (typeof value === "string" && PLAIN_AMOUNT.test(value.trim())) amount = Number(value.trim());
	return Number.isFinite(amount) && amount > 0 && amount <= MAX_AMOUNT_PESOS ? amount : null;
}

export function parseModelContent(content: string): ParsedTransaction {
	let parsed: unknown;
	try {
		parsed = JSON.parse(stripFences(content));
	} catch {
		return { ...EMPTY };
	}
	if (typeof parsed !== "object" || parsed === null || Array.isArray(parsed)) return { ...EMPTY };

	const obj = parsed as Record<string, unknown>;
	return {
		type: TRANSACTION_TYPES.find((t) => t === obj.type) ?? null,
		depositAccount: cleanString(obj.depositAccount),
		toDepositAccount: cleanString(obj.toDepositAccount),
		destinationAccount: cleanString(obj.destinationAccount),
		amount: cleanAmount(obj.amount),
		description: cleanString(obj.description),
	};
}
