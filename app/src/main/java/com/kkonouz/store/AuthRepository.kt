package com.kkonouz.store

import android.content.Context
import org.json.JSONObject

/**
 * There is no password form in the app: the customer logs in once on the website's own login page (every method it
 * offers, MFA included) inside AuthWebActivity, and the hand-off code from that session is traded here for API tokens.
 */
object AuthRepository {
    fun isLoggedIn(): Boolean = ApiClient.tokenStore.load() != null

    fun userName(): String? = ApiClient.tokenStore.load()?.userName

    /** Trades the one-time hand-off code (plus the PKCE verifier) for tokens and stores them encrypted. */
    suspend fun exchange(context: Context, code: String, verifier: String) {
        val data = ApiClient.post("auth/exchange", JSONObject().put("code", code).put("verifier", verifier)).getJSONObject("data")
        val name = data.optJSONObject("user")?.str("name")
        ApiClient.tokenStore.save(data.getString("access_token"), data.getString("refresh_token"), name)
        DeviceRegistrar.registerAsync(context)
    }

    /** Local sign-out always happens, even if the server cannot be reached. The website session is ended by the caller. */
    suspend fun logout(context: Context) {
        val session = ApiClient.tokenStore.load()

        if (session != null) {
            try {
                val body = JSONObject().put("refresh_token", session.refresh)
                PushPrefs.token(context)?.let { body.put("fcm_token", it) }
                ApiClient.post("auth/logout", body)
            } catch (e: Exception) {
                // The token family expires on its own; the local session is cleared below regardless.
            }
        }

        ApiClient.tokenStore.clear()
        PushPrefs.markPending(context)
    }
}
