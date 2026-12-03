package com.example.cuentaconmigo.core.network

import com.example.cuentaconmigo.domain.model.ParsedTransaction
import com.example.cuentaconmigo.domain.repository.TransactionParserRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Named
import javax.inject.Singleton

@Singleton
class ProxyTransactionParser @Inject constructor(
    private val client: OkHttpClient,
    @Named("ai_proxy_url") baseUrl: String
) : TransactionParserRepository {

    private val parseUrl = baseUrl.trimEnd('/') + "/parse"

    override suspend fun parseTranscript(
        transcript: String,
        partial: ParsedTransaction?,
        depositAccountNames: List<String>,
        destinationAccountNames: List<String>
    ): ParsedTransaction = withContext(Dispatchers.IO) {
        val body = buildParseRequestJson(transcript, partial, depositAccountNames, destinationAccountNames)
            .toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder().url(parseUrl).post(body).build()

        // IOException propagates to the caller's generic error handling; cancellation is rethrown as is.
        val (code, responseBody) = client.newCall(request).execute().use { response ->
            response.code to response.body?.string()
        }
        mapProxyResponse(code, responseBody)
    }
}
