package com.kkonouz.store

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * يتوقع الخادم رسائل data-only بالحقول: type (new_book | order_status | promo)، title، body، url.
 * الرسائل data-only تصل إلى onMessageReceived في المقدمة والخلفية معًا.
 */
class KonouzMessagingService : FirebaseMessagingService() {

    companion object {
        const val CH_NEW_BOOKS = "new_books"
        const val CH_ORDERS = "order_status"
        const val CH_PROMOS = "promotions"

        fun ensureChannel(ctx: Context) {
            if (Build.VERSION.SDK_INT < 26) return
            val nm = ctx.getSystemService(NotificationManager::class.java)
            fun make(id: String, nameRes: Int, importance: Int) {
                if (nm.getNotificationChannel(id) == null) {
                    nm.createNotificationChannel(NotificationChannel(id, ctx.getString(nameRes), importance))
                }
            }
            make(CH_NEW_BOOKS, R.string.channel_name, NotificationManager.IMPORTANCE_DEFAULT)
            make(CH_ORDERS, R.string.channel_orders, NotificationManager.IMPORTANCE_HIGH)
            make(CH_PROMOS, R.string.channel_promos, NotificationManager.IMPORTANCE_LOW)
        }
    }

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        PushPrefs.saveToken(this, token)
        DeviceRegistrar.registerAsync(this)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val data = message.data
        val title = (message.notification?.title ?: data["title"])?.take(120) ?: getString(R.string.app_name)
        val body = (message.notification?.body ?: data["body"])?.take(500) ?: return
        val channel = when (data["type"]) {
            "order_status" -> CH_ORDERS
            "promo", "promotion" -> CH_PROMOS
            else -> CH_NEW_BOOKS
        }
        // لا يُمرَّر إلا رابط https على موقعنا؛ أي شيء آخر يُهمل
        val url = data["url"]?.takeIf { UrlPolicy.isOwnUrl(it) }
        show(title, body, url, channel)
    }

    private fun show(title: String, body: String, url: String?, channelId: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) return

        ensureChannel(this)

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (url != null) putExtra("url", url)
        }
        val id = System.currentTimeMillis().toInt()
        val pending = PendingIntent.getActivity(
            this, id, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_stat_book)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        getSystemService(NotificationManager::class.java).notify(id, notification)
    }
}
