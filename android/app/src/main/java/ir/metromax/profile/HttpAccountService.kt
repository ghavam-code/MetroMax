package ir.metromax.profile

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * The account steps against MetroMax's own server (see docs/proposals/identity-api.md). The app never
 * talks to Shahkar or an SMS provider itself: their keys live only on the server, which calls a
 * licensed Shahkar provider. Only HTTPS; the national code and mobile are sent, never logged.
 *
 * Failure reasons ([AccountResult.Failed.reason]) are fixed codes the screen turns into text:
 * wrong_code, expired, mismatch, rate_limited, provider_down, session, network, server.
 */
class HttpAccountService(context: Context, baseUrl: String) : AccountService {
    private val base = baseUrl.trimEnd('/')
    private val prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE)

    init {
        require(base.startsWith("https://")) { "account server must use https" }
    }

    override val online = true

    // The code is sent with an empty 204 as the answer; the calls that return data must get JSON back
    // (an HTML 200 from a captive portal or a proxy is not an answer from the server).
    override suspend fun requestCode(mobile: String) =
        post(
            "/v1/auth/otp",
            buildJsonObject { put("mobile", mobile) },
            auth = false,
            needsJson = false
        ).result()

    override suspend fun verifyCode(mobile: String, code: String): AccountResult {
        val r = post(
            "/v1/auth/otp/verify",
            buildJsonObject { put("mobile", mobile); put("code", code) },
            auth = false
        )
        if (r is Reply.Ok) {
            val token =
                r.body?.get("token")?.let { runCatching { it.jsonPrimitive.content }.getOrNull() }
                    ?.takeIf { it.isNotBlank() }
                    ?: return AccountResult.Failed("server")
            prefs.edit().putString(KEY_TOKEN, token).apply()
        }
        return r.result()
    }

    override suspend fun verifyIdentity(nationalId: String, mobile: String): AccountResult {
        val r = post(
            "/v1/identity/shahkar",
            buildJsonObject { put("nationalId", nationalId); put("mobile", mobile) },
            auth = true
        )
        if (r !is Reply.Ok) return r.result()
        return when (r.body?.get("match")
            ?.let { runCatching { it.jsonPrimitive.booleanOrNull }.getOrNull() }) {
            true -> AccountResult.Ok
            false -> AccountResult.Failed("mismatch")
            null -> AccountResult.Failed("server")
        }
    }

    // Payment needs the bank gateway's own page: not part of this step.
    override suspend fun buy(plan: ProPlan, renewal: Boolean) = AccountResult.NeedsServer

    override suspend fun redeemInvite(code: String) =
        post(
            "/v1/invites/redeem",
            buildJsonObject { put("code", code) },
            auth = true,
            needsJson = true
        ).result()

    private sealed interface Reply {
        data class Ok(val body: JsonObject?) : Reply
        data class Error(val reason: String) : Reply
    }

    private fun Reply.result(): AccountResult = when (this) {
        is Reply.Ok -> AccountResult.Ok
        is Reply.Error -> AccountResult.Failed(reason)
    }

    private suspend fun post(
        path: String,
        body: JsonObject,
        auth: Boolean,
        needsJson: Boolean = true
    ): Reply =
        try {
            send(path, body, auth, needsJson)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            Reply.Error("network")
        } catch (_: Exception) {
            Reply.Error("server")
        }

    private suspend fun send(
        path: String,
        body: JsonObject,
        auth: Boolean,
        needsJson: Boolean
    ): Reply = withContext(Dispatchers.IO) {
        val token = prefs.getString(KEY_TOKEN, null)
        if (auth && token == null) return@withContext Reply.Error("session")
        val conn = (URL(base + path).openConnection() as HttpURLConnection)
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 20_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("Accept", "application/json")
            if (auth) conn.setRequestProperty("Authorization", "Bearer $token")
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = conn.responseCode
            // At most 64 KB are read: a wrong or hostile server cannot fill the memory.
            val text = (if (status in 200..299) conn.inputStream else conn.errorStream)?.use { s ->
                readLimited(
                    s,
                    MAX_BODY
                )
            }.orEmpty()
            val json = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull()
            when {
                status in 200..299 -> if (needsJson && json == null) Reply.Error("server") else Reply.Ok(
                    json
                )

                status == 401 -> {
                    // Expired or revoked: the mobile must be confirmed again.
                    if (auth) prefs.edit().remove(KEY_TOKEN).apply()
                    Reply.Error(
                        if (auth) "session" else (json?.get("error")?.jsonPrimitive?.content
                            ?: "wrong_code")
                    )
                }

                status == 410 -> Reply.Error("expired")
                status == 429 -> Reply.Error("rate_limited")
                status == 503 || status == 502 || status == 504 -> Reply.Error("provider_down")
                else -> Reply.Error(json?.get("error")?.jsonPrimitive?.content ?: "server")
            }
        } catch (_: IOException) {
            Reply.Error("network")
        } catch (e: RuntimeException) {
            // A bad address, a security policy, an unexpected body: never a crash of the screen.
            Reply.Error("server")
        } finally {
            conn.disconnect()
        }
    }

    /** Reads at most [max] bytes (API 29 has no readNBytes). */
    private fun readLimited(input: InputStream, max: Int): String {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (out.size() < max) {
            val n = input.read(buf, 0, minOf(buf.size, max - out.size()))
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    private companion object {
        const val KEY_TOKEN = "token"
        const val MAX_BODY = 64 * 1024
    }
}
