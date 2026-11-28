package com.kkonouz.store

import android.content.Context
import android.net.Uri

/**
 * سياسة الروابط الوحيدة في التطبيق (قائمة سماح صريحة، بلا endsWith).
 * - الموقع: https فقط ومضيفان محددان.
 * - بوابة الدفع: مضيفات https من res/values/hosts.xml تُفتح داخل WebView ليبقى الرجوع إلى المتجر داخل التطبيق.
 * - غير ذلك: يُفتح خارجيًا فقط إن كان المخطط ضمن القائمة المسموحة.
 */
object UrlPolicy {
    private val OWN_HOSTS = setOf("kkonouz.com", "www.kkonouz.com")
    private val EXTERNAL_SCHEMES = setOf("https", "http", "mailto", "tel", "sms", "smsto", "whatsapp", "geo")

    fun parse(url: String?): Uri? {
        if (url.isNullOrBlank()) return null
        return try { Uri.parse(url) } catch (_: Exception) { null }
    }

    /** يرفض الحيل الشائعة: user@host، منفذ صريح، الشرطة المائلة العكسية. */
    private fun isCleanAuthority(uri: Uri): Boolean =
        uri.userInfo == null && uri.port == -1 && !uri.toString().contains('\\')

    fun isOwnHost(uri: Uri?): Boolean {
        if (uri == null || !isCleanAuthority(uri)) return false
        val host = uri.host?.lowercase() ?: return false
        return host in OWN_HOSTS
    }

    fun isOwn(uri: Uri?): Boolean = uri != null && uri.scheme.equals("https", ignoreCase = true) && isOwnHost(uri)

    fun isOwnUrl(url: String?): Boolean = isOwn(parse(url))

    /** http على مضيف الموقع يُرفع إلى https؛ يعيد null إن لم ينطبق. */
    fun upgradeOwnHttp(uri: Uri): Uri? =
        if (uri.scheme.equals("http", ignoreCase = true) && isOwnHost(uri)) uri.buildUpon().scheme("https").build() else null

    fun isPaymentGateway(context: Context, uri: Uri): Boolean {
        if (!uri.scheme.equals("https", ignoreCase = true) || !isCleanAuthority(uri)) return false
        val host = uri.host?.lowercase() ?: return false
        return context.resources.getStringArray(R.array.payment_hosts).any { entry ->
            // "*.satim.dz" matches any sub-domain of satim.dz (the dot is part of the match: "evilsatim.dz" does not).
            if (entry.startsWith("*.")) host.endsWith(entry.substring(1), ignoreCase = true) else entry.equals(host, ignoreCase = true)
        }
    }

    /** https with a plain host (no user@host, explicit port or backslash): the only kind of address a payment flow may use. */
    fun isCleanHttps(uri: Uri): Boolean = uri.scheme.equals("https", ignoreCase = true) && isCleanAuthority(uri)

    fun canLoadInApp(context: Context, uri: Uri): Boolean = isOwn(uri) || isPaymentGateway(context, uri)

    fun isAllowedExternal(uri: Uri): Boolean = uri.scheme?.lowercase() in EXTERNAL_SCHEMES
}
