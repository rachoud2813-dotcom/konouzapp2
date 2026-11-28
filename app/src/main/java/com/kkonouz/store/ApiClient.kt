package com.kkonouz.store

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException

/** An error answered by the server ({"error":{"code","message"}}) or an unreadable reply. Network failures stay plain IOExceptions. */
class ApiException(val status: Int, val code: String, message: String) : IOException(message)

/**
 * Client of com_konouzmobileapi: https://kkonouz.com/index.php?konouz_api=v1/<path>
 * - Private calls send the access token in X-Konouz-Token and, on a 401 invalid_token, refresh once
 *   (one refresh at a time) and retry. A failed refresh logs the user out.
 * - POST and DELETE are never retried automatically (no accidental duplicates); a GET is retried twice after a network failure.
 *   The only repeated call is the same request after a token refresh, which the server rejected unprocessed.
 * - Redirects are not followed: the API answers directly.
 */
object ApiClient {
    private const val BASE = "https://kkonouz.com/index.php?konouz_api=v1/"
    private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    private val client = Http.client.newBuilder().followRedirects(false).followSslRedirects(false).build()
    private val refreshLock = Mutex()

    /** Answers of auth/refresh that mean "this refresh token is finished": the customer has to sign in again. */
    private val DEAD_REFRESH_CODES = setOf("invalid_refresh_token", "account_unavailable", "invalid_request")

    /** Technical reason shown under error messages, only in debug builds: customers never see exception names. */
    fun failureNote(): String = if (BuildConfig.DEBUG && lastFailure.isNotEmpty()) "\n\n($lastFailure)" else ""

    /** Short technical reason of the last failed call (e.g. "SocketTimeoutException"), shown under error messages. */
    @Volatile
    var lastFailure: String = ""
        private set
    private lateinit var tokens: TokenStore

    fun init(store: TokenStore) {
        tokens = store
    }

    val tokenStore: TokenStore get() = tokens

    suspend fun get(path: String, query: Map<String, String> = emptyMap(), auth: Boolean = false): JSONObject =
        call("GET", path, query, null, auth)

    suspend fun post(path: String, body: JSONObject, auth: Boolean = false): JSONObject =
        call("POST", path, emptyMap(), body, auth)

    suspend fun delete(path: String): JSONObject = call("DELETE", path, emptyMap(), null, true)

    private suspend fun call(method: String, path: String, query: Map<String, String>, body: JSONObject?, auth: Boolean): JSONObject {
        val access = if (auth) (tokens.load()?.access ?: throw ApiException(401, "unauthorized", "Login required")) else null

        try {
            return executeWithRetry(method, path, query, body, access)
        } catch (e: ApiException) {
            lastFailure = "HTTP ${e.status} ${e.code}"
            if (auth && e.status == 401 && e.code == "invalid_token") {
                val fresh = refreshAccessToken(access)

                try {
                    return execute(method, path, query, body, fresh)
                } catch (second: ApiException) {
                    // A brand-new token refused (e.g. the account was suspended): the screens ask to sign in again.
                    // The tokens stay; the next refresh will say "account_unavailable" and clear them.
                    if (second.status == 401) throw ApiException(401, "session_expired", "Please sign in again.")
                    throw second
                }
            }
            throw e
        } catch (e: IOException) {
            lastFailure = e.javaClass.simpleName + (e.message?.let { ": " + it.take(80) } ?: "")
            throw e
        }
    }

    /**
     * Only GET is repeated, and only after a network-level failure (timeout, reset connection, stale keep-alive):
     * it changes nothing on the server, and the host sometimes drops the first connection. A reply from the
     * server (even an error) is never retried here.
     */
    private suspend fun executeWithRetry(method: String, path: String, query: Map<String, String>, body: JSONObject?, access: String?): JSONObject {
        var attempt = 0

        while (true) {
            try {
                return execute(method, path, query, body, access)
            } catch (e: ApiException) {
                throw e
            } catch (e: IOException) {
                if (method != "GET" || attempt >= 2) throw e
                attempt += 1
                delay(400L * attempt)
            }
        }
    }

    private suspend fun refreshAccessToken(stale: String?): String = refreshLock.withLock {
        val current = tokens.load() ?: throw ApiException(401, "session_expired", "Login required")

        // Another call may have refreshed while we waited for the lock.
        if (current.access != stale) return@withLock current.access

        try {
            val data = execute("POST", "auth/refresh", emptyMap(), JSONObject().put("refresh_token", current.refresh), null).getJSONObject("data")
            tokens.save(data.getString("access_token"), data.getString("refresh_token"), current.userName)
            data.getString("access_token")
        } catch (e: ApiException) {
            // Only an answer that says the refresh token itself is finished ends the session. A rate limit (429),
            // a firewall page (403 "bad_response") or a server error says nothing about the token: the session
            // is kept and the caller shows a temporary error instead of signing the customer out.
            if (e.status in 400..499 && e.code in DEAD_REFRESH_CODES) {
                tokens.clear()
                throw ApiException(401, "session_expired", "Please sign in again.")
            }
            throw e
        }
    }

    private suspend fun execute(method: String, path: String, query: Map<String, String>, body: JSONObject?, access: String?): JSONObject {
        val url = (BASE + path).toHttpUrl().newBuilder().apply {
            query.forEach { (k, v) -> addQueryParameter(k, v) }
        }.build()

        val builder = Request.Builder().url(url).header("Accept", "application/json")

        if (access != null) {
            builder.header("X-Konouz-Token", access)
        }

        when (method) {
            "POST" -> builder.post((body ?: JSONObject()).toString().toRequestBody(JSON_TYPE))
            "DELETE" -> builder.delete()
            else -> builder.get()
        }

        return withContext(Dispatchers.IO) {
            client.newCall(builder.build()).execute().use { response ->
                val text = response.body?.string().orEmpty()
                val json = try {
                    JSONObject(text)
                } catch (e: JSONException) {
                    null
                } ?: throw ApiException(response.code, "bad_response", "Unexpected server response")

                val error = json.optJSONObject("error")

                if (!response.isSuccessful || error != null) {
                    throw ApiException(response.code, error?.optString("code").orEmpty().ifEmpty { "error" }, error?.optString("message").orEmpty())
                }

                json
            }
        }
    }
}
