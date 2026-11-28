package com.kkonouz.store

import android.webkit.WebView
import org.json.JSONObject

/**
 * Brand styling for the website's login and registration pages, shown inside the app's login screen.
 * The CSS is injected after the page is drawn (the pages are Joomla's own, so only generic selectors are used:
 * headings, labels, inputs, the submit button and links). Colours: navy #153E8E, royal blue #2356C1, gold #D5B258.
 * Nothing here changes how the form works: it only changes how it looks.
 */
object AuthStyle {

    private const val CSS = """
html,body{background:#F4F6FC !important}
body > *{background-image:none !important}
body::before{content:"دار كنوز للطباعة والنشر والتوزيع";display:block;position:sticky;top:0;z-index:99999;
  background:#153E8E;color:#D5B258;text-align:center;font-weight:800;font-size:17px;padding:14px 12px;
  border-bottom:3px solid #D5B258}
h1,h2,h3{color:#153E8E !important;font-weight:800 !important}
label,legend{color:#153E8E !important;font-weight:700 !important}
input[type=text],input[type=password],input[type=email],input[type=tel],input[type=number],select,textarea{
  border:1.5px solid #CBD5EE !important;border-radius:14px !important;background:#F8FAFF !important;
  color:#153E8E !important;min-height:52px !important;box-shadow:none !important}
input:focus,select:focus,textarea:focus{border-color:#2356C1 !important;
  box-shadow:0 0 0 3px rgba(35,86,193,.18) !important;outline:none !important}
button[type=submit],input[type=submit],.btn-primary,.btn-success{background:#153E8E !important;color:#FFFFFF !important;
  border:0 !important;border-radius:28px !important;min-height:54px !important;font-weight:800 !important;
  font-size:17px !important;box-shadow:0 6px 16px rgba(21,62,142,.28) !important}
button[type=submit]:active,input[type=submit]:active,.btn-primary:active{background:#2356C1 !important}
a{color:#2356C1 !important;font-weight:700 !important}
input[type=checkbox],input[type=radio]{accent-color:#153E8E}
"""

    /** Adds (or refreshes) the style element in the current page. Safe to call several times per page. */
    fun apply(view: WebView) {
        val script = "(function(){var s=document.getElementById('kk-auth-css');" +
            "if(!s){s=document.createElement('style');s.id='kk-auth-css';(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=" + JSONObject.quote(CSS) + ";})();"
        view.evaluateJavascript(script, null)
    }
}
