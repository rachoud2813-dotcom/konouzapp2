package com.kkonouz.store

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.messaging.FirebaseMessaging
import androidx.core.app.NotificationManagerCompat

/**
 * حالة الإشعارات المحلية. رمز FCM ليس سرًّا لكنه يُحفظ محليًا فقط ريثما تُسجَّل الأجهزة في
 * واجهة Joomla (المرحلة 4)؛ لا يُرسل إلى أي خادم من هذه النسخة.
 */
object PushPrefs {
    private const val FILE = "konouz_push"
    private const val KEY_TOKEN = "fcm_token"
    private const val KEY_PENDING = "token_pending_registration"
    const val TOPIC_NEW_BOOKS = "new_books"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun saveToken(ctx: Context, token: String) {
        prefs(ctx).edit().putString(KEY_TOKEN, token).putBoolean(KEY_PENDING, true).apply()
    }

    fun token(ctx: Context): String? = prefs(ctx).getString(KEY_TOKEN, null)

    fun markRegistered(ctx: Context) {
        prefs(ctx).edit().putBoolean(KEY_PENDING, false).apply()
    }

    /** After sign-out the next account on this phone must register the same token again. */
    fun markPending(ctx: Context) {
        prefs(ctx).edit().putBoolean(KEY_PENDING, true).apply()
    }

    fun isRegistrationPending(ctx: Context): Boolean = prefs(ctx).getBoolean(KEY_PENDING, false)

    /** يجلب الرمز الحالي ويحفظه إن تغيّر. آمن إن لم يكن Firebase مُهيَّأً. */
    fun refreshToken(ctx: Context) {
        try {
            if (FirebaseApp.getApps(ctx).isEmpty()) return
            FirebaseMessaging.getInstance().token.addOnSuccessListener { t ->
                if (!t.isNullOrBlank() && t != token(ctx)) saveToken(ctx, t)
            }
        } catch (_: Exception) { }
    }

    /** الاشتراك بموضوع «كتب جديدة» بعد تفعيل الإشعارات فقط. */
    fun ensureTopics(ctx: Context) {
        try {
            if (FirebaseApp.getApps(ctx).isEmpty()) return
            if (!NotificationManagerCompat.from(ctx).areNotificationsEnabled()) return
            FirebaseMessaging.getInstance().subscribeToTopic(TOPIC_NEW_BOOKS)
        } catch (_: Exception) { }
    }
}
