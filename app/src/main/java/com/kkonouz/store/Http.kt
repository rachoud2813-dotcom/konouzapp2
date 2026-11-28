package com.kkonouz.store

import android.os.Build
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * One OkHttp client for the API and for images.
 * - No cookie jar (OkHttp default): the API must never receive website cookies.
 * - A browser-shaped User-Agent that ends with KonouzApp/<version>: the host's firewall answers
 *   403 "Malware detected" to default client agents such as okhttp/x. It is a display/firewall hint only,
 *   never an authentication factor.
 */
object Http {
    /**
     * The exact User-Agent of the shopping WebView (set by the screens that own one). Requests that act on the
     * customer's website session (cart, receipt) send the same one, so the website sees one and the same browser.
     */
    @Volatile
    var webViewUserAgent: String? = null

    /** The User-Agent for requests that continue the WebView's session. */
    val sessionUserAgent: String
        get() = webViewUserAgent ?: userAgent

    val userAgent: String
        get() = "Mozilla/5.0 (Linux; Android ${Build.VERSION.RELEASE}) KonouzApp/${BuildConfig.VERSION_NAME}"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(4, 20, TimeUnit.SECONDS))
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val request = chain.request()
                chain.proceed(if (request.header("User-Agent") == null) request.newBuilder().header("User-Agent", userAgent).build() else request)
            }
            .build()
    }
}
