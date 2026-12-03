/**
 * Validation of the request body the app sends to POST /parse.
 *
 * The Worker never trusts the client: every field is checked for type and size
 * before anything is sent to the AI provider, so malformed or oversized input
 * costs nothing.
 */

export const LIMITS = {
	transcriptMaxLength: 500,
	maxAccounts: 50,
	accountNameMaxLength: 60,
} as const;

export const TRANSACTION_TYPES = ["INCOME", "EXPENSE", "TRANSFER"] as const;
export type TransactionType = (typeof TRANSACTION_TYPES)[number];

export interface PartialTransaction {
	type?: TransactionType;
	depositAccount?: string;
	toDepositAccount?: string;
	destinationAccount?: string;
	amount?: number;
}

export interface ParseRequest {
	transcript: string;
	depositAccounts: string[];
	destinationAccounts: string[];
	partial?: PartialTransaction;
}

export type ValidationResult = { ok: true; value: ParseRequest } | { ok: false; error: string };

const PARTIAL_NAME_FIELDS = ["depositAccount", "toDepositAccount", "destinationAccount"] as const;

class ValidationError extends Error {}

const isPlainObject = (value: unknown): value is Record<string, unknown> =>
	typeof value === "object" && value !== null && !Array.isArray(value);

function requireAccountName(value: unknown, field: string): string {
	if (typeof value !== "string") throw new ValidationError(`${field} must be a string`);
	const name = value.trim();
	if (name.length === 0) throw new ValidationError(`${field} must not be blank`);
	if (name.length > LIMITS.accountNameMaxLength) {
		throw new ValidationError(`${field} exceeds ${LIMITS.accountNameMaxLength} characters`);
	}
	return name;
}

function requireAccountList(value: unknown, field: string, minSize: number): string[] {
	if (!Array.isArray(value)) throw new ValidationError(`${field} must be an array`);
	if (value.length < minSize) throw new ValidationError(`${field} must have at least ${minSize} item(s)`);
	if (value.length > LIMITS.maxAccounts) {
		throw new ValidationError(`${field} exceeds ${LIMITS.maxAccounts} items`);
	}
	return value.map((item, i) => requireAccountName(item, `${field}[${i}]`));
}

function requireTranscript(value: unknown): string {
	if (typeof value !== "string") throw new ValidationError("transcript must be a string");
	const transcript = value.trim();
	if (transcript.length === 0) throw new ValidationError("transcript must not be blank");
	if (transcript.length > LIMITS.transcriptMaxLength) {
		throw new ValidationError(`transcript exceeds ${LIMITS.transcriptMaxLength} characters`);
	}
	return transcript;
}

/** Null fields mean "unknown" and are dropped; unknown keys are ignored. */
function parsePartial(value: unknown): PartialTransaction {
	if (!isPlainObject(value)) throw new ValidationError("partial must be an object");
	const partial: PartialTransaction = {};

	if (value.type != null) {
		if (!TRANSACTION_TYPES.includes(value.type as TransactionType)) {
			throw new ValidationError(`partial.type must be one of ${TRANSACTION_TYPES.join(", ")}`);
		}
		partial.type = value.type as TransactionType;
	}

	for (const field of PARTIAL_NAME_FIELDS) {
		if (value[field] != null) partial[field] = requireAccountName(value[field], `partial.${field}`);
	}

	if (value.amount != null) {
		if (typeof value.amount !== "number" || !Number.isFinite(value.amount) || value.amount <= 0) {
			throw new ValidationError("partial.amount must be a positive number");
		}
		partial.amount = value.amount;
	}

	return partial;
}

export function validateParseRequest(body: unknown): ValidationResult {
	try {
		if (!isPlainObject(body)) throw new ValidationError("body must be a JSON object");

		const value: ParseRequest = {
			transcript: requireTranscript(body.transcript),
			depositAccounts: requireAccountList(body.depositAccounts, "depositAccounts", 1),
			destinationAccounts: requireAccountList(body.destinationAccounts, "destinationAccounts", 0),
		};
		if (body.partial != null) value.partial = parsePartial(body.partial);

		return { ok: true, value };
	} catch (e) {
		if (e instanceof ValidationError) return { ok: false, error: e.message };
		throw e;
	}
}
