package com.kkonouz.store

import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Adds a book to the website's cart, with the same request the website's own "add to cart" button sends
 * (task cart.addToCart: items, initiator, _method). The cart belongs to the website's session, so the call carries
 * the WebView's cookies and hands any cookie the server sets back to the WebView: the cart the customer opens next
 * (in the shopping WebView) is the very one the book was added to. Stock and quantity rules stay the website's:
 * a refusal comes back as a message.
 */
object CartApi {
    private const val SITE = "https://kkonouz.com"
    const val CART_URL = "$SITE/index.php?option=com_easystore&view=cart"

    sealed class Result {
        object Added : Result()
        data class Failed(val message: String?) : Result()
    }

    suspend fun add(productId: Int, quantity: Int = 1): Result = withContext(Dispatchers.IO) {
        val cookies = CookieManager.getInstance()
        val items = JSONArray().put(JSONObject().put("product_id", productId).put("quantity", quantity))
        val body = FormBody.Builder()
            .add("items", items.toString())
            .add("initiator", "cart-button")
            .add("_method", "POST")
            .build()
        val request = Request.Builder()
            .url("$SITE/index.php?option=com_easystore&lang=ar&task=cart.addToCart&format=json")
            .post(body)
            .header("X-Requested-With", "XMLHttpRequest")
            .header("Accept", "application/json")
            .header("User-Agent", Http.sessionUserAgent)
            .apply { cookies.getCookie(SITE)?.takeIf { it.isNotBlank() }?.let { header("Cookie", it) } }
            .build()

        try {
            // Redirects are not followed: a redirected POST would be replayed as a GET and "succeed" without adding.
            val client = Http.client.newBuilder().followRedirects(false).followSslRedirects(false).build()

            client.newCall(request).execute().use { response ->
                response.headers("Set-Cookie").forEach { cookies.setCookie(SITE, it) }
                cookies.flush()

                val json = try { JSONObject(response.body?.string().orEmpty()) } catch (_: Exception) { null }

                // The website answers a real add with a JSON list of the cart's items; anything else is not an add.
                if (response.isSuccessful && json?.opt("data") is JSONArray) {
                    Result.Added
                } else {
                    // The website's refusal text (out of stock, quantity limits...) when it sent one.
                    Result.Failed(json?.optJSONObject("data")?.optString("message")?.takeIf { it.isNotEmpty() } ?: json?.optString("message")?.takeIf { it.isNotEmpty() })
                }
            }
        } catch (e: IOException) {
            Result.Failed(null)
        }
    }
}
