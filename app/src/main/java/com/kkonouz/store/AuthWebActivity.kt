package com.kkonouz.store

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Bundle
import android.view.View
import android.webkit.CookieManager
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kkonouz.store.databinding.ActivityAuthWebBinding
import kotlinx.coroutines.launch

/**
 * Opens the server's hand-off address in its own WebView. If the customer is not logged in on the website, the server
 * shows the normal login page and returns here afterwards; once logged in, the page carries a one-time code, which this
 * screen reads and trades (with the PKCE verifier) for API tokens. The website session stays in the shared cookie store,
 * so the shopping WebView is logged in too: one login for both.
 */
class AuthWebActivity : AppCompatActivity() {

    private lateinit var b: ActivityAuthWebBinding
    private var verifier = ""
    private var exchanging = false

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityAuthWebBinding.inflate(layoutInflater)
        setContentView(b.root)

        verifier = savedInstanceState?.getString(STATE_VERIFIER) ?: Pkce.newVerifier()

        // Same bottom bar as the other screens; "account" is this screen's own tab.
        NavBar.setup(this, R.id.nav_account)
        hideBarWhileTyping()

        b.webView.settings.apply {
            javaScriptEnabled = true   // the website's login page needs it
            domStorageEnabled = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            allowFileAccess = false
            setGeolocationEnabled(false)
            // Same marker as the shopping WebView: the site then hides the social-login buttons, which cannot complete here.
            userAgentString = "$userAgentString KonouzApp/${BuildConfig.VERSION_NAME}"
            Http.webViewUserAgent = userAgentString
        }
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(b.webView, false)
        }

        b.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                UrlPolicy.upgradeOwnHttp(uri)?.let {
                    view.loadUrl(it.toString())
                    return true
                }
                // Only our own pages: nothing else may take over this screen.
                return !UrlPolicy.isOwn(uri)
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                b.progress.visibility = View.VISIBLE
                b.messageBox.visibility = View.GONE
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                // Styled as soon as the page can be drawn, so the plain version is not seen first.
                if (!isHandoffPage(url)) AuthStyle.apply(view)
            }

            override fun onPageFinished(view: WebView, url: String) {
                b.progress.visibility = View.GONE

                if (isHandoffPage(url)) {
                    readCode(view)
                } else {
                    AuthStyle.apply(view)
                }
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) showMessage(R.string.offline_message)
            }

            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                showMessage(R.string.error_ssl_message)
            }
        }

        b.btnRetry.setOnClickListener { start() }
        b.btnClose.setOnClickListener { finish() }

        if (savedInstanceState == null) {
            start()
        } else {
            b.webView.restoreState(savedInstanceState)
        }
    }

    /** The bar would ride up above the keyboard (adjustResize), so it is hidden while the keyboard is open. */
    private var layoutListener: android.view.ViewTreeObserver.OnGlobalLayoutListener? = null

    private fun hideBarWhileTyping() {
        val root = b.authRoot
        val bar = findViewById<View>(R.id.navBarInclude)
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            val r = android.graphics.Rect()
            root.getWindowVisibleDisplayFrame(r)
            val keyboard = root.rootView.height - r.bottom > root.rootView.height * 0.15
            bar.visibility = if (keyboard) View.GONE else View.VISIBLE
        }
        layoutListener = listener
        root.viewTreeObserver.addOnGlobalLayoutListener(listener)
    }

    private fun start() {
        exchanging = false
        b.messageBox.visibility = View.GONE
        b.webView.loadUrl(HANDOFF_URL + Pkce.challenge(verifier))
    }

    private fun isHandoffPage(url: String): Boolean {
        val uri = Uri.parse(url)
        return UrlPolicy.isOwn(uri) && uri.getQueryParameter("konouz_api") == "v1/auth/handoff"
    }

    private fun readCode(view: WebView) {
        view.evaluateJavascript(
            "(function(){var e=document.getElementById('kk-code');return e?e.getAttribute('data-code'):'';})()"
        ) { raw ->
            val code = raw?.trim('"').orEmpty()

            if (code.matches(CODE_PATTERN)) {
                exchange(code)
            } else {
                showMessage(R.string.auth_error)
            }
        }
    }

    private fun exchange(code: String) {
        if (exchanging) return
        exchanging = true
        b.progress.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                AuthRepository.exchange(applicationContext, code, verifier)
                setResult(RESULT_OK)
                finish()
            } catch (e: Exception) {
                exchanging = false
                b.progress.visibility = View.GONE
                showMessage(R.string.auth_error)
            }
        }
    }

    private fun showMessage(textRes: Int) {
        b.progress.visibility = View.GONE
        b.tvMessage.setText(textRes)
        b.messageBox.visibility = View.VISIBLE
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_VERIFIER, verifier)
        b.webView.saveState(outState)
    }

    override fun onDestroy() {
        layoutListener?.let { b.authRoot.viewTreeObserver.removeOnGlobalLayoutListener(it) }
        b.webView.destroy()
        super.onDestroy()
    }

    private companion object {
        const val STATE_VERIFIER = "verifier"
        const val HANDOFF_URL = "https://kkonouz.com/index.php?konouz_api=v1/auth/handoff&challenge="
        val CODE_PATTERN = Regex("[a-f0-9]{64}")
    }
}
