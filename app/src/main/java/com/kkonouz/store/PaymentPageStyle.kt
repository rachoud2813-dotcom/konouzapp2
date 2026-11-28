package com.kkonouz.store

import android.webkit.WebView
import org.json.JSONObject

/**
 * Brand colours for the website's own payment result pages (success and cancel) shown in the shopping WebView.
 * The page itself, with every field and action SATIM requires, is the website's: only colours and button shapes
 * change here, and only on pages with the "kk-view-payment" body class that the site plugin adds.
 */
object PaymentPageStyle {

    private const val CSS = """
body.kk-view-payment h1,body.kk-view-payment h2,body.kk-view-payment h3{color:#153E8E !important}
body.kk-view-payment a{color:#2356C1 !important}
body.kk-view-payment a.btn,body.kk-view-payment .btn,body.kk-view-payment button[type=submit]{
  background:#153E8E !important;color:#FFFFFF !important;border:0 !important;border-radius:28px !important;
  font-weight:800 !important;box-shadow:0 6px 16px rgba(21,62,142,.25) !important}
"""

    fun isPaymentPage(url: String): Boolean = url.contains("/component/easystore/payment")

    fun apply(view: WebView) {
        val script = "(function(){var s=document.getElementById('kk-pay-css');" +
            "if(!s){s=document.createElement('style');s.id='kk-pay-css';(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=" + JSONObject.quote(CSS) + ";})();"
        view.evaluateJavascript(script, null)
    }
}
