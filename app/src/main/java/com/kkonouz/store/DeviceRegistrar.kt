package com.kkonouz.store

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/**
 * Registers this phone's FCM token with the logged-in account. It stays "pending" until the server accepts it,
 * and is retried at login, when Firebase issues a new token, and at app start. Guests are never registered.
 */
object DeviceRegistrar {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun registerAsync(context: Context) {
        val app = context.applicationContext
        scope.launch { register(app) }
    }

    private suspend fun register(context: Context) {
        if (!AuthRepository.isLoggedIn()) return
        val token = PushPrefs.token(context) ?: return
        if (!PushPrefs.isRegistrationPending(context)) return

        try {
            ApiClient.post(
                "devices",
                JSONObject().put("fcm_token", token).put("app_version", BuildConfig.VERSION_NAME).put("locale", Locale.getDefault().toLanguageTag()),
                auth = true
            )
            PushPrefs.markRegistered(context)
        } catch (e: Exception) {
            // Stays pending; the next trigger retries.
        }
    }
}
