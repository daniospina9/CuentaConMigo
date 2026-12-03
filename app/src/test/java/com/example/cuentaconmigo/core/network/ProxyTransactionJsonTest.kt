package com.example.cuentaconmigo.core.network

import com.example.cuentaconmigo.domain.model.ParsedTransaction
import com.example.cuentaconmigo.domain.model.TransactionType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ProxyTransactionJsonTest {

    // ---- request ----

    @Test
    fun request_withoutPartial_hasNoPartialKey() {
        val json = JSONObject(buildParseRequestJson("gaste 5 mil", null, listOf("Nequi"), listOf("Comida")))
        assertEquals("gaste 5 mil", json.getString("transcript"))
        assertEquals("Nequi", json.getJSONArray("depositAccounts").getString(0))
        assertEquals("Comida", json.getJSONArray("destinationAccounts").getString(0))
        assertFalse(json.has("partial"))
    }

    @Test
    fun request_withFullPartial_convertsCentavosToPesos() {
        val partial = ParsedTransaction(
            type = TransactionType.TRANSFER,
            depositAccountName = "Nequi",
            toDepositAccountName = "Bancolombia",
            destinationAccountName = "Comida",
            amount = 2_000_000L
        )
        val p = JSONObject(buildParseRequestJson("x", partial, emptyList(), emptyList())).getJSONObject("partial")
        assertEquals("TRANSFER", p.getString("type"))
        assertEquals("Nequi", p.getString("depositAccount"))
        assertEquals("Bancolombia", p.getString("toDepositAccount"))
        assertEquals("Comida", p.getString("destinationAccount"))
        assertEquals(20000.0, p.getDouble("amount"), 0.0)
    }

    @Test
    fun request_partialAmountKeepsDecimalsExactly() {
        val partial = ParsedTransaction(amount = 150_050L)
        val raw = buildParseRequestJson("x", partial, emptyList(), emptyList())
        val p = JSONObject(raw).getJSONObject("partial")
        assertEquals(1500.5, p.getDouble("amount"), 0.0)
        assertFalse(raw.contains("1500.4"))
    }

    @Test
    fun request_partialWithOnlyNulls_isOmitted() {
        val json = JSONObject(buildParseRequestJson("x", ParsedTransaction(description = "ignored"), emptyList(), emptyList()))
        assertFalse(json.has("partial"))
    }

    @Test
    fun request_partialOmitsNullFields() {
        val json = JSONObject(buildParseRequestJson("x", ParsedTransaction(type = TransactionType.INCOME), emptyList(), emptyList()))
        val p = json.getJSONObject("partial")
        assertEquals("INCOME", p.getString("type"))
        assertFalse(p.has("amount"))
        assertFalse(p.has("depositAccount"))
    }

    @Test
    fun request_preservesSpanishAccents() {
        val raw = buildParseRequestJson("pagué el almuerzo", null, listOf("Cuenta Ahorros Ñandú"), listOf("Alimentación"))
        val json = JSONObject(raw)
        assertEquals("pagué el almuerzo", json.getString("transcript"))
        assertEquals("Cuenta Ahorros Ñandú", json.getJSONArray("depositAccounts").getString(0))
        assertEquals("Alimentación", json.getJSONArray("destinationAccounts").getString(0))
    }

    // ---- response ----

    @Test
    fun response_fullExpense() {
        val r = parseParseResponseJson(
            """{"type":"EXPENSE","depositAccount":"Nequi","toDepositAccount":null,"destinationAccount":"Comida","amount":20000,"description":"almuerzo"}"""
        )
        assertEquals(TransactionType.EXPENSE, r.type)
        assertEquals("Nequi", r.depositAccountName)
        assertNull(r.toDepositAccountName)
        assertEquals("Comida", r.destinationAccountName)
        assertEquals(2_000_000L, r.amount)
        assertEquals("almuerzo", r.description)
    }

    @Test
    fun response_transfer() {
        val r = parseParseResponseJson(
            """{"type":"TRANSFER","depositAccount":"Nequi","toDepositAccount":"Bancolombia","destinationAccount":null,"amount":100,"description":null}"""
        )
        assertEquals(TransactionType.TRANSFER, r.type)
        assertEquals("Bancolombia", r.toDepositAccountName)
        assertNull(r.destinationAccountName)
        assertEquals(10_000L, r.amount)
    }

    @Test
    fun response_jsonNullsAreNullNotLiteralString() {
        val r = parseParseResponseJson(
            """{"type":null,"depositAccount":null,"toDepositAccount":null,"destinationAccount":null,"amount":null,"description":null}"""
        )
        assertEquals(ParsedTransaction(), r)
    }

    @Test
    fun response_missingBlankAndLiteralNullStringsAreNull() {
        val r = parseParseResponseJson("""{"depositAccount":"  ","destinationAccount":"null","description":""}""")
        assertEquals(ParsedTransaction(), r)
    }

    @Test
    fun response_unknownTypeIsNull() {
        assertNull(parseParseResponseJson("""{"type":"REFUND"}""").type)
    }

    @Test
    fun response_amountDecimalsToCentavos() {
        assertEquals(150_050L, parseParseResponseJson("""{"amount":1500.5}""").amount)
    }

    @Test
    fun response_amountRoundsHalfUp() {
        assertEquals(151L, parseParseResponseJson("""{"amount":1.505}""").amount)
    }

    @Test
    fun response_invalidAmountsAreNull() {
        assertNull(parseParseResponseJson("""{"amount":0}""").amount)
        assertNull(parseParseResponseJson("""{"amount":-5}""").amount)
        assertNull(parseParseResponseJson("""{"amount":"20000"}""").amount)
        assertNull(parseParseResponseJson("""{"amount":true}""").amount)
    }

    @Test
    fun response_malformedJsonIsEmpty() {
        assertEquals(ParsedTransaction(), parseParseResponseJson("not json {"))
        assertEquals(ParsedTransaction(), parseParseResponseJson(""))
    }

    // ---- status mapping ----

    @Test
    fun map_200ParsesBody() {
        val r = mapProxyResponse(200, """{"type":"INCOME","amount":10}""")
        assertEquals(TransactionType.INCOME, r.type)
        assertEquals(1000L, r.amount)
    }

    @Test
    fun map_200NullBodyIsEmpty() {
        assertEquals(ParsedTransaction(), mapProxyResponse(200, null))
    }

    @Test
    fun map_429ThrowsRateLimit() {
        try {
            mapProxyResponse(429, """{"error":{"code":"RATE_LIMITED","message":"x"}}""")
            fail("expected RateLimitException")
        } catch (e: RateLimitException) {
            assertTrue(true)
        }
    }

    @Test
    fun map_5xxThrowsServerException() {
        for (code in listOf(500, 502, 503)) {
            try {
                mapProxyResponse(code, """{"secret":"body"}""")
                fail("expected ProxyServerException for $code")
            } catch (e: ProxyServerException) {
                assertEquals(code, e.code)
                assertFalse(e.message.orEmpty().contains("secret"))
            }
        }
    }

    @Test
    fun map_4xxThrowsRequestException() {
        for (code in listOf(400, 404, 413, 415)) {
            try {
                mapProxyResponse(code, """{"secret":"body"}""")
                fail("expected ProxyRequestException for $code")
            } catch (e: ProxyRequestException) {
                assertEquals(code, e.code)
                assertFalse(e.message.orEmpty().contains("secret"))
            }
        }
    }

    // ---- request limits ----

    @Test
    fun request_limitConstantsMirrorWorker() {
        assertEquals(500, TRANSCRIPT_MAX_LENGTH)
        assertEquals(50, MAX_ACCOUNTS)
        assertEquals(60, ACCOUNT_NAME_MAX_LENGTH)
    }

    @Test
    fun request_transcriptTrimmedAndCapped() {
        val json = JSONObject(buildParseRequestJson("  " + "a".repeat(600) + "  ", null, emptyList(), emptyList()))
        assertEquals("a".repeat(500), json.getString("transcript"))
        val trimmed = JSONObject(buildParseRequestJson("  hola  ", null, emptyList(), emptyList()))
        assertEquals("hola", trimmed.getString("transcript"))
    }

    @Test
    fun request_accountNamesTrimmedBlankDroppedDistinctAndCapped() {
        val long = "n".repeat(61)
        val json = JSONObject(
            buildParseRequestJson(
                "x", null,
                listOf("  Nequi ", "", "   ", "Nequi", long, "Bancolombia"),
                emptyList()
            )
        )
        val arr = json.getJSONArray("depositAccounts")
        assertEquals(3, arr.length())
        assertEquals("Nequi", arr.getString(0))
        assertEquals("n".repeat(60), arr.getString(1))
        assertEquals("Bancolombia", arr.getString(2))
    }

    @Test
    fun request_accountListCappedAt50() {
        val names = (1..60).map { "Cat$it" }
        val json = JSONObject(buildParseRequestJson("x", null, emptyList(), names))
        assertEquals(50, json.getJSONArray("destinationAccounts").length())
    }

    @Test
    fun request_partialAccountBeyondCapIsMovedToFront() {
        val names = (1..60).map { "Cat$it" }
        val partial = ParsedTransaction(destinationAccountName = " Cat55 ")
        val json = JSONObject(buildParseRequestJson("x", partial, emptyList(), names))
        val arr = json.getJSONArray("destinationAccounts")
        assertEquals(50, arr.length())
        assertEquals("Cat55", arr.getString(0))
        assertEquals("Cat1", arr.getString(1))
        val p = json.getJSONObject("partial")
        assertEquals("Cat55", p.getString("destinationAccount"))
    }

    @Test
    fun request_partialDepositAccountBeyondCapIsKept() {
        val names = (1..60).map { "Acc$it" }
        val partial = ParsedTransaction(depositAccountName = "Acc58", toDepositAccountName = "Acc59")
        val arr = JSONObject(buildParseRequestJson("x", partial, names, emptyList())).getJSONArray("depositAccounts")
        assertEquals(50, arr.length())
        val all = (0 until arr.length()).map { arr.getString(it) }
        assertTrue(all.contains("Acc58"))
        assertTrue(all.contains("Acc59"))
    }

    @Test
    fun request_partialStringFieldsTrimmedBlankOmittedAndCapped() {
        val partial = ParsedTransaction(
            depositAccountName = "   ",
            destinationAccountName = "d".repeat(70),
            toDepositAccountName = "  Banco  "
        )
        val p = JSONObject(buildParseRequestJson("x", partial, emptyList(), emptyList())).getJSONObject("partial")
        assertFalse(p.has("depositAccount"))
        assertEquals("d".repeat(60), p.getString("destinationAccount"))
        assertEquals("Banco", p.getString("toDepositAccount"))
    }
}
