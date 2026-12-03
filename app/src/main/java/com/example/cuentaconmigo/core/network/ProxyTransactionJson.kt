package com.example.cuentaconmigo.core.network

import com.example.cuentaconmigo.domain.model.ParsedTransaction
import com.example.cuentaconmigo.domain.model.TransactionType
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigDecimal
import java.math.RoundingMode

private const val HTTP_OK = 200
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val HTTP_SERVER_ERROR_MIN = 500
private const val HTTP_SERVER_ERROR_MAX = 599
private const val HTTP_CLIENT_ERROR_MIN = 400
private const val HTTP_CLIENT_ERROR_MAX = 499

/** Request limits mirroring proxy/src/validation.ts. String.take counts UTF-16 units like JS .length. */
const val TRANSCRIPT_MAX_LENGTH = 500
const val MAX_ACCOUNTS = 50
const val ACCOUNT_NAME_MAX_LENGTH = 60

/** The Worker answered with a 5xx status. Message carries the status code only. */
class ProxyServerException(val code: Int) : IOException("Proxy server error: HTTP $code")

/** The Worker rejected the request (4xx other than 429). Message carries the status code only. */
class ProxyRequestException(val code: Int) : IOException("Proxy request rejected: HTTP $code")

private fun String.normalizeName(): String? =
    trim().take(ACCOUNT_NAME_MAX_LENGTH).takeIf { it.isNotEmpty() }

private fun normalizeAccountNames(names: List<String>, priority: Set<String>): List<String> {
    val normalized = names.mapNotNull { it.normalizeName() }.distinct()
    val (first, rest) = normalized.partition { it in priority }
    return (first + rest).take(MAX_ACCOUNTS)
}

/** Builds the JSON body for POST /parse. Partial amount goes out in pesos, null fields are omitted. */
fun buildParseRequestJson(
    transcript: String,
    partial: ParsedTransaction?,
    depositAccountNames: List<String>,
    destinationAccountNames: List<String>
): String {
    val depositPartial = partial?.depositAccountName?.normalizeName()
    val toDepositPartial = partial?.toDepositAccountName?.normalizeName()
    val destinationPartial = partial?.destinationAccountName?.normalizeName()
    val priority = setOfNotNull(depositPartial, toDepositPartial, destinationPartial)

    val root = JSONObject()
    root.put("transcript", transcript.trim().take(TRANSCRIPT_MAX_LENGTH))
    root.put("depositAccounts", JSONArray(normalizeAccountNames(depositAccountNames, priority)))
    root.put("destinationAccounts", JSONArray(normalizeAccountNames(destinationAccountNames, priority)))

    val partialJson = JSONObject()
    partial?.type?.let { partialJson.put("type", it.name) }
    depositPartial?.let { partialJson.put("depositAccount", it) }
    toDepositPartial?.let { partialJson.put("toDepositAccount", it) }
    destinationPartial?.let { partialJson.put("destinationAccount", it) }
    partial?.amount?.let { centavos ->
        val pesos = BigDecimal.valueOf(centavos).movePointLeft(2)
        if (centavos % 100L == 0L) {
            partialJson.put("amount", centavos / 100L)
        } else {
            partialJson.put("amount", pesos.toDouble())
        }
    }
    if (partialJson.length() > 0) root.put("partial", partialJson)

    return root.toString()
}

/** Parses the Worker's 200 response. Never throws: malformed input yields an all-null result. */
fun parseParseResponseJson(json: String): ParsedTransaction {
    return try {
        val obj = JSONObject(json.trim())
        ParsedTransaction(
            type = when (obj.stringOrNull("type")) {
                "INCOME" -> TransactionType.INCOME
                "EXPENSE" -> TransactionType.EXPENSE
                "TRANSFER" -> TransactionType.TRANSFER
                else -> null
            },
            depositAccountName = obj.stringOrNull("depositAccount"),
            toDepositAccountName = obj.stringOrNull("toDepositAccount"),
            destinationAccountName = obj.stringOrNull("destinationAccount"),
            amount = obj.pesosAsCentavosOrNull("amount"),
            description = obj.stringOrNull("description")
        )
    } catch (_: Exception) {
        ParsedTransaction()
    }
}

/**
 * Maps an HTTP status + body to a result. 200 parses (null body yields an empty result);
 * 429 throws [RateLimitException], 5xx [ProxyServerException], other 4xx [ProxyRequestException].
 * Exception messages never include the body.
 */
fun mapProxyResponse(code: Int, body: String?): ParsedTransaction = when {
    code == HTTP_TOO_MANY_REQUESTS -> throw RateLimitException()
    code in HTTP_SERVER_ERROR_MIN..HTTP_SERVER_ERROR_MAX -> throw ProxyServerException(code)
    code in HTTP_CLIENT_ERROR_MIN..HTTP_CLIENT_ERROR_MAX -> throw ProxyRequestException(code)
    code == HTTP_OK && body != null -> parseParseResponseJson(body)
    else -> ParsedTransaction()
}

private fun JSONObject.stringOrNull(key: String): String? {
    if (!has(key) || isNull(key)) return null
    val value = opt(key) as? String ?: return null
    return value.trim().takeIf { it.isNotEmpty() && it != "null" }
}

private fun JSONObject.pesosAsCentavosOrNull(key: String): Long? {
    if (!has(key) || isNull(key)) return null
    val number = opt(key) as? Number ?: return null
    val pesos = try {
        BigDecimal(number.toString())
    } catch (_: NumberFormatException) {
        return null
    }
    if (pesos.signum() <= 0) return null
    return pesos.multiply(BigDecimal(100)).setScale(0, RoundingMode.HALF_UP).toLong()
}
