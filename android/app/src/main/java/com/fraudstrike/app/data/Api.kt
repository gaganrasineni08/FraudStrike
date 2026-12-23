package com.fraudstrike.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/** [offline] is true when the server could not be reached at all (as opposed to answering with an error). */
class ApiException(message: String, val offline: Boolean = false) : Exception(message)

/** Talks to the FraudStrike backend (FastAPI). */
class FraudStrikeApi(private val baseUrl: () -> String) {

    suspend fun isOnline(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val c = open("/health", timeoutMs = 2500)
            c.requestMethod = "GET"
            // Any web server can answer 200; only FraudStrike answers with this body.
            c.responseCode == 200 && HEALTHY.containsMatchIn(c.inputStream.bufferedReader().use { it.readText() })
        }.getOrDefault(false)
    }

    suspend fun check(req: CheckRequest, deep: Boolean, session: String, ctx: DeviceContextBody): Verdict =
        when (req) {
            is CheckRequest.Link -> post("/check/url", json.encodeToString(UrlCheckBody(req.url, deep, session, ctx)), deep)
            is CheckRequest.Message -> post("/check/sms",
                json.encodeToString(SmsCheckBody(req.sender.trim(), req.body, deep, session, ctx)), deep)
            is CheckRequest.Upi -> post("/check/upi", json.encodeToString(UpiCheckBody(req.uri.trim(), session, ctx)), false)
        }

    private companion object {
        val HEALTHY = Regex(""""status"\s*:\s*"ok"""")
    }

    private fun open(path: String, timeoutMs: Int): HttpURLConnection {
        val c = URL(baseUrl().trimEnd('/') + path).openConnection() as HttpURLConnection
        c.connectTimeout = 3000
        c.readTimeout = timeoutMs
        return c
    }

    private suspend fun post(path: String, body: String, deep: Boolean): Verdict = withContext(Dispatchers.IO) {
        if (baseUrl().isEmpty()) throw ApiException("No FraudStrike server is set up yet. Add its address in Settings.", offline = true)
        try {
            val c = open(path, timeoutMs = if (deep) 20_000 else 6_000)
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                val err = c.errorStream?.bufferedReader()?.readText().orEmpty()
                throw ApiException(if (code == 422) "The server could not read this input." else "Server error ($code). ${err.take(120)}")
            }
            json.decodeFromString<Verdict>(c.inputStream.bufferedReader().readText())
        } catch (e: SocketTimeoutException) {
            throw ApiException("The check took too long. Try again, or turn off deep check.")
        } catch (e: IOException) {
            throw ApiException("Can't reach the FraudStrike server at ${baseUrl()}. Check the address in Settings.", offline = true)
        } catch (e: IllegalArgumentException) { // includes SerializationException: the reply was not a verdict
            throw ApiException("${baseUrl()} answered, but it isn't a FraudStrike server. Check the address in Settings.", offline = true)
        }
    }
}
