package com.kkonouz.store

import android.webkit.WebView
import org.json.JSONObject

/**
 * Two things for the website's cart, applied to every page of the site shown in the shopping WebView:
 *
 * 1. After an "add to cart" button of the website itself (the cards on the home page...) succeeds, the full cart
 *    page opens, like after the native book page's button, instead of the site's side drawer. The hook wraps the
 *    page's own request (cart.addToCart, XMLHttpRequest and fetch) and only reacts to a successful ADD: quantity
 *    changes in the drawer or cart page (initiator "mini-cart" / "cart-page"), "buy now" and requests made while
 *    the cart page is open are left alone.
 * 2. Brand colours for the cart page (pages with the "kk-view-cart" body class the site plugin adds).
 */
object CartPageStyle {

    private const val CSS = """
body.kk-view-cart{background:#F4F6FC !important}
body.kk-view-cart > *{background-image:none !important}
body.kk-view-cart h1,body.kk-view-cart h2,body.kk-view-cart h3{color:#153E8E !important}
body.kk-view-cart table{border-color:#E3E8F5 !important}
body.kk-view-cart th{background:#E8EEFB !important;color:#153E8E !important;font-weight:800 !important}
body.kk-view-cart td a,body.kk-view-cart td h4,body.kk-view-cart td .product-title{color:#153E8E !important;font-weight:700 !important}
body.kk-view-cart input[type=number],body.kk-view-cart input[type=text]{
  border:1.5px solid #CBD5EE !important;border-radius:10px !important;color:#153E8E !important}
body.kk-view-cart a{color:#2356C1 !important}
body.kk-view-cart thead,body.kk-view-cart thead tr,body.kk-view-cart thead th,body.kk-view-cart thead td,
body.kk-view-cart table > tr:first-child > *{background:#E8EEFB !important;color:#153E8E !important}
body.kk-view-cart a.btn,body.kk-view-cart .btn,body.kk-view-cart button[type=submit],
body.kk-view-cart a[href*="checkout"],body.kk-view-cart button[class*="checkout"]{
  background:#153E8E !important;color:#FFFFFF !important;border:0 !important;border-radius:28px !important;
  font-weight:800 !important;box-shadow:0 6px 16px rgba(21,62,142,.25) !important}
body.kk-view-cart .kk-secondary{background:#FFFFFF !important;color:#153E8E !important;border:1.5px solid #153E8E !important;
  box-shadow:none !important;text-decoration:none !important}
"""

    private const val HOOK = """
(function(){
  if (window.__kkCartHook) return;
  window.__kkCartHook = true;
  var CART = '__CART__';
  function isAdd(url, initiator) {
    if (!url || url.indexOf('task=cart.addToCart') < 0) return false;
    if (initiator === 'mini-cart' || initiator === 'cart-page' || initiator === 'buy-now') return false;
    var cls = document.body ? document.body.className : '';
    return cls.indexOf('kk-view-cart') < 0;
  }
  function initiatorOf(body) {
    try {
      if (body && typeof body.get === 'function') return String(body.get('initiator') || '');
      if (typeof body === 'string') { var m = body.match(/initiator=([^&]*)/); return m ? decodeURIComponent(m[1]) : ''; }
    } catch (e) {}
    return '';
  }
  var open = XMLHttpRequest.prototype.open, send = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function(m, u) { this.__kkUrl = String(u || ''); return open.apply(this, arguments); };
  XMLHttpRequest.prototype.send = function(body) {
    var xhr = this;
    if (isAdd(xhr.__kkUrl, initiatorOf(body))) {
      xhr.addEventListener('load', function() {
        if (xhr.status >= 200 && xhr.status < 300) { window.location.href = CART; }
      });
    }
    return send.apply(this, arguments);
  };
  if (window.fetch) {
    var original = window.fetch;
    window.fetch = function(input, init) {
      var url = (typeof input === 'string') ? input : ((input && input.url) || '');
      var promise = original.apply(this, arguments);
      if (isAdd(url, initiatorOf(init && init.body))) {
        promise.then(function(r) { if (r && r.ok) { window.location.href = CART; } });
      }
      return promise;
    };
  }
})();
"""

    /** "Continue shopping" is the secondary action: outlined, next to the filled checkout button (the cart renders late). */
    private const val SECONDARY = """
(function(){
  function mark(){
    var els = document.querySelectorAll('body.kk-view-cart a, body.kk-view-cart button');
    for (var i = 0; i < els.length; i++) {
      if (/متابعة التسوق|Continuer (vos|mes) achats|Continue shopping/i.test(els[i].textContent || '')) { els[i].classList.add('kk-secondary'); }
    }
  }
  mark(); setTimeout(mark, 700); setTimeout(mark, 2000);
})();
"""

    /** Adds (or refreshes) the colours and installs the add-to-cart hook in the current page. Safe to repeat. */
    fun apply(view: WebView) {
        val style = "(function(){var s=document.getElementById('kk-cart-css');" +
            "if(!s){s=document.createElement('style');s.id='kk-cart-css';(document.head||document.documentElement).appendChild(s);}" +
            "s.textContent=" + JSONObject.quote(CSS) + ";})();"
        view.evaluateJavascript(style, null)
        view.evaluateJavascript(HOOK.replace("__CART__", CartApi.CART_URL), null)
        view.evaluateJavascript(SECONDARY, null)
    }
}
