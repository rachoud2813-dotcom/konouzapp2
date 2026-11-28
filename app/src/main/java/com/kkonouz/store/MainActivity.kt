package com.kkonouz.store

import android.Manifest
import android.app.DownloadManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.view.View
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.SslErrorHandler
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import androidx.core.content.ContextCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.kkonouz.store.databinding.ActivityMainBinding

class MainActivity : AppCompatActivity() {

    private lateinit var b: ActivityMainBinding
    private var suppressNav = false
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var notifAskedThisSession = false
    private var launchCount = 0

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) PushPrefs.ensureTopics(this)
        }

    // رفع الملفات والصور من صفحات الموقع (بدون أذونات تخزين: يستخدم منتقي ملفات النظام)
    private val fileChooser =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
            val cb = fileCallback
            fileCallback = null
            cb?.onReceiveValue(
                if (res.resultCode == RESULT_OK)
                    WebChromeClient.FileChooserParams.parseResult(res.resultCode, res.data)
                else null
            )
        }

    private companion object {
        const val HOME = AppUrls.HOME
        const val AUTHORS = AppUrls.AUTHORS

        private const val PAYMENT_FLOW_MAX_MS = 15 * 60 * 1000L

        /** Address parts that are never a book: checkout, cart, account and the like (no lookup, no delay). */
        private val NOT_BOOK_PARTS = setOf(
            "component", "checkout", "checkout-now", "cart", "payment", "profile", "orders", "order", "wishlist",
            "compare", "users", "login", "registration", "contact", "authors", "brands", "search", "tags"
        )

        /**
         * true: during a payment, https pages of any host load in the app (a safety net for a bank's card-check
         * page on a domain the list does not know). false: only the hosts in hosts.xml (satim.dz and its
         * sub-domains). Switch to false once a full payment in the PRODUCTION environment has worked without it.
         */
        private const val ALLOW_ANY_HTTPS_DURING_PAYMENT = true

        /** EasyStore pages that belong to "my account" (a product page also has com_easystore in its address). */
        private val ACCOUNT_VIEW = Regex("view=(profile|orders?|customer|address(es)?|wishlist)")

        /** The website's own home pages (desktop home): the Home tab is the right one for them too. */
        private val SITE_HOMES = setOf("https://kkonouz.com", "https://kkonouz.com/ar", "https://kkonouz.com/en", "https://kkonouz.com/fr")

        const val PREFS = "konouz_prefs"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        b = ActivityMainBinding.inflate(layoutInflater)
        setContentView(b.root)

        val prefs = getSharedPreferences(PREFS, MODE_PRIVATE)
        launchCount = prefs.getInt("launch_count", 0)
        if (savedInstanceState == null) {
            launchCount += 1
            prefs.edit().putInt("launch_count", launchCount).apply()
        }

        setupWebView()
        setupBottomNav()

        b.swipe.setOnRefreshListener { reloadSafely() }
        b.swipe.setOnChildScrollUpCallback { _, _ -> b.webView.scrollY > 0 }
        b.retry.setOnClickListener {
            b.offline.visibility = View.GONE
            reloadSafely()
        }
        b.fabShare.setOnClickListener { shareCurrentPage() }
        b.fabSearch.setOnClickListener { NavBar.open(this, Intent(this, CatalogActivity::class.java)) }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (backToAccountNow()) {
                    returnToAccount = false
                    NavBar.open(this@MainActivity, Intent(this@MainActivity, AccountActivity::class.java))
                    finish()
                } else if (b.webView.canGoBack()) {
                    b.webView.goBack()
                } else {
                    finish()
                }
            }
        })

        readReturnFlag(intent)
        readPaymentFlag(intent)
        readProductFlag(intent)

        if (savedInstanceState == null) {
            b.webView.loadUrl(urlFrom(intent) ?: HOME)
        } else {
            b.webView.restoreState(savedInstanceState)
        }

        initPush()

        // The first read of the stored session goes through the Keystore: do it off the main thread.
        Thread { ApiClient.tokenStore.load() }.start()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readReturnFlag(intent)
        readPaymentFlag(intent)
        readProductFlag(intent)
        urlFrom(intent)?.let { loadFresh(it) }
    }

    /**
     * Loads a tab's page without showing the previous page meanwhile (otherwise tapping "authors" briefly shows
     * the home page first). The WebView is shown again as soon as the new page can be drawn.
     */
    private val showAgain = Runnable { if (!errorShown) b.webView.visibility = View.VISIBLE }

    private fun loadFresh(url: String) {
        syncNav(url) // light the target's tab right away, not after the page starts loading
        val current = b.webView.url?.trimEnd('/')
        b.webView.removeCallbacks(showAgain)

        if (current != url.trimEnd('/')) {
            b.webView.visibility = View.INVISIBLE
            b.webView.postDelayed(showAgain, 8000) // safety net
        }
        b.webView.loadUrl(url)
    }

    /** رابط قادم من إشعار أو من رابط خارجي؛ يُقبل فقط https على kkonouz.com / www.kkonouz.com. */
    private fun urlFrom(intent: Intent?): String? {
        val uri = UrlPolicy.parse(intent?.data?.toString() ?: intent?.getStringExtra("url")) ?: return null
        val fixed = UrlPolicy.upgradeOwnHttp(uri) ?: uri
        return if (UrlPolicy.isOwn(fixed)) fixed.toString() else null
    }

    /**
     * إعادة تحميل بطلب GET دائمًا. WebView.reload() على صفحة ناتجة عن POST قد يعيد إرسال النموذج
     * (طلب مكرر)، لذلك نعيد فتح الرابط الحالي بـ GET بدل ذلك.
     */
    private fun reloadSafely() {
        val current = UrlPolicy.parse(b.webView.url)
        if (current != null && UrlPolicy.canLoadInApp(this, current)) {
            b.webView.loadUrl(current.toString())
        } else {
            b.webView.loadUrl(HOME)
        }
    }

    /** يُطلب إذن الإشعارات بسياق: عند فتح «حسابي»، أو من التشغيل الثاني، مرة واحدة كحد أقصى لكل جلسة. */
    private fun maybeAskNotificationPermission() {
        if (Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED
        ) {
            PushPrefs.ensureTopics(this)
            return
        }
        if (notifAskedThisSession) return
        notifAskedThisSession = true
        AlertDialog.Builder(this)
            .setTitle(R.string.notif_title)
            .setMessage(R.string.notif_message)
            .setPositiveButton(R.string.notif_allow) { _, _ ->
                notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            .setNegativeButton(R.string.notif_later, null)
            .show()
    }

    private fun initPush() {
        KonouzMessagingService.ensureChannel(this)
        PushPrefs.refreshToken(this)
        PushPrefs.ensureTopics(this)
        DeviceRegistrar.registerAsync(this)
    }

    /** The website's own book page the customer asked for (the "order the book" button): not handed to the native page. */
    private var siteProductMode = false
    private var passThroughUrl: String? = null

    /** Aliases already looked up: a book's id (no second request) and addresses that are definitely not books. */
    private val knownBooks = HashMap<String, Int>()
    private val notBooks = HashSet<String>()

    /** True while the customer is on the website's own book pages (asked with "view the page on the site"). */
    private fun readProductFlag(intent: Intent?) {
        siteProductMode = intent?.getBooleanExtra("allow_product_page", false) == true
    }

    /**
     * A pretty book address, like /ar/law/criminal-law/book-alias (language, menu, category, book alias): it holds
     * no book number, so the alias is looked up on the server. Pages under /component/ and index.php are not books.
     */
    private fun productAliasOf(uri: android.net.Uri): String? {
        if (!UrlPolicy.isOwn(uri) || uri.query?.contains("option=") == true) return null

        val parts = uri.pathSegments
        val rest = if (parts.firstOrNull()?.length == 2) parts.drop(1) else parts

        // category/book (2 parts) or menu/category/book (3 or more). Shop, account and checkout pages are never books.
        if (rest.size < 2 || rest.any { it.lowercase() in NOT_BOOK_PARTS || it.equals("index.php", ignoreCase = true) }) {
            return null
        }

        val alias = rest.last()

        return alias.takeIf { it !in notBooks && !it.all { c -> c.isDigit() } && Regex("^[\\p{L}\\p{N}_-]{1,255}$").matches(it) }
    }

    private fun openBookPage(id: Int, url: String) {
        b.progress.visibility = View.GONE
        startActivity(
            Intent(this, ProductActivity::class.java)
                .putExtra(ProductActivity.EXTRA_ID, id)
                .putExtra(ProductActivity.EXTRA_URL, url)
        )
    }

    /** Asks the server whether the alias is a book: yes opens the native page, no (or no connection) loads the page as usual. */
    private fun openBookByAlias(alias: String, url: String) {
        val cached = knownBooks[alias]

        if (cached != null) {
            openBookPage(cached, url)
            return
        }

        b.progress.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                val id = ApiClient.get("books/by-alias", mapOf("alias" to alias)).getJSONObject("data").optInt("id")

                if (id > 0) {
                    knownBooks[alias] = id
                    openBookPage(id, url)
                    return@launch
                }
            } catch (e: ApiException) {
                // 404: not a book, remembered so the next tap does not ask again. Other errors just load the page.
                if (e.status == 404) notBooks.add(alias)
            } catch (_: Exception) {
                // No connection: the website page loads normally below.
            }

            passThroughUrl = url
            b.webView.loadUrl(url)
        }
    }

    /** "...?option=com_easystore&view=product&id=N": a book page of the website (the address with the book's number). */
    private fun productIdOf(uri: android.net.Uri): Int {
        if (!UrlPolicy.isOwn(uri) || uri.getQueryParameter("view") != "product") return 0

        return uri.getQueryParameter("id")?.toIntOrNull() ?: 0
    }

    /** The payment result address the customer asked to see on the website (details button): not intercepted. */
    private var allowedPaymentUrl: String? = null
    private var handledPaymentUrl: String? = null

    private fun readPaymentFlag(intent: Intent?) {
        allowedPaymentUrl = if (intent?.getBooleanExtra("allow_payment_page", false) == true) urlFrom(intent) else null
    }

    /**
     * True while the customer is inside the payment flow (checkout -> bank gateway -> bank card check -> back to the
     * site). Inside it, https pages of ANY host load in this WebView: if the gateway or the bank's card-check page
     * opened in the device browser instead, the customer would come back without the app's session. The flow starts
     * from an allow-listed gateway or from a redirect that the website's own checkout/payment page makes, and ends
     * when the WebView returns to the website.
     */
    private var inPaymentFlow = false

    private var paymentFlowStartedAt = 0L

    /** The wide "any https page" rule only lives for PAYMENT_FLOW_MAX_MS after the flow started. */
    private fun paymentFlowActive(): Boolean {
        if (inPaymentFlow && System.currentTimeMillis() - paymentFlowStartedAt > PAYMENT_FLOW_MAX_MS) setPaymentFlow(false)

        return inPaymentFlow
    }

    private fun setPaymentFlow(on: Boolean) {
        if (inPaymentFlow == on) return
        inPaymentFlow = on
        if (on) paymentFlowStartedAt = System.currentTimeMillis()
        // Some card-check pages are embedded from another host and need their cookies; only while paying.
        android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(b.webView, on)
    }

    /**
     * True if the last finished website page was a checkout, payment or cart page. Read from the body classes the
     * site plugin adds (kk-view-checkout ...), so it works whatever the pretty address of those pages is.
     */
    private var lastPageIsCheckout = false

    private fun classifyPage(view: WebView, url: String) {
        if (!UrlPolicy.isOwn(UrlPolicy.parse(url))) return

        view.evaluateJavascript("(function(){return document.body?document.body.className:'';})()") { raw ->
            lastPageIsCheckout = Regex("kk-view-(checkout|payment|cart)").containsMatchIn(raw.orEmpty())
        }
    }

    /** A redirect (or script/form submit without a tap) made by our own checkout/payment page toward another host. */
    private fun isCheckoutRedirect(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
        val current = UrlPolicy.parse(view.url) ?: return false

        return UrlPolicy.isOwn(current) && (lastPageIsCheckout || isCheckoutUrl(current.toString())) &&
            (request.isRedirect || !request.hasGesture())
    }

    /** ".../component/easystore/payment?layout=success|cancel": the website's payment result pages. */
    private fun isPaymentResult(uri: android.net.Uri): Boolean {
        if (!UrlPolicy.isOwn(uri)) return false
        val onPaymentPage = uri.path.orEmpty().contains("/component/easystore/payment") || uri.getQueryParameter("view") == "payment"

        return onPaymentPage && uri.getQueryParameter("layout") in setOf("success", "cancel")
    }

    /** Opens the native result screen for the address; false if the address must load normally. */
    private fun showPaymentResult(uri: android.net.Uri): Boolean {
        val url = uri.toString()

        if (!isPaymentResult(uri) || url == allowedPaymentUrl) return false
        if (uri.getQueryParameter("layout") == "success" && !PaymentResultActivity.NATIVE_SUCCESS) return false
        if (url == handledPaymentUrl) return true // already handed over (redirect + page start report the same address)

        handledPaymentUrl = url
        val orderId = (uri.getQueryParameter("es_order_id") ?: uri.getQueryParameter("order_id"))?.toIntOrNull() ?: 0
        startActivity(
            Intent(this, PaymentResultActivity::class.java)
                .putExtra(PaymentResultActivity.EXTRA_URL, url)
                .putExtra(PaymentResultActivity.EXTRA_SUCCESS, uri.getQueryParameter("layout") == "success")
                .putExtra(PaymentResultActivity.EXTRA_ORDER_ID, orderId)
        )

        return true
    }

    /** Set when the page was opened from the account screen ("my data", "contact us"): Back returns there. */
    private var returnToAccount = false
    private var accountEntryIndex = -1

    private fun readReturnFlag(intent: Intent?) {
        returnToAccount = intent?.getBooleanExtra("return_to_account", false) == true
        accountEntryIndex = -1
    }

    /** True if Back should leave the page for the account screen (we are on the page that was opened from it). */
    private fun backToAccountNow(): Boolean =
        returnToAccount && (accountEntryIndex < 0 || b.webView.copyBackForwardList().currentIndex <= accountEntryIndex)

    /** True while the app's own error screen is showing: the WebView's built-in error page must stay hidden. */
    private var errorShown = false

    private fun showError(titleRes: Int, messageRes: Int) {
        errorShown = true
        b.webView.visibility = View.INVISIBLE
        b.swipe.isRefreshing = false
        b.progress.visibility = View.GONE
        b.errorTitle.setText(titleRes)
        b.errorMessage.setText(messageRes)
        b.offline.visibility = View.VISIBLE
    }

    /** Checkout, payment or cart page of the website: a path SEGMENT or the "view" parameter, not any text in the address. */
    private fun isCheckoutUrl(url: String): Boolean {
        val uri = UrlPolicy.parse(url) ?: return false
        val pages = setOf("checkout", "payment", "cart")
        val segments = uri.path.orEmpty().lowercase().split('/').filter { it.isNotEmpty() }

        return segments.any { it in pages } || uri.getQueryParameter("view")?.lowercase() in pages
    }

    private fun setupWebView() {
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)

        b.webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(false)
            builtInZoomControls = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            cacheMode = WebSettings.LOAD_DEFAULT
            allowFileAccess = false
            setGeolocationEnabled(false)
            // للعرض فقط (وضع التطبيق في إضافة Joomla): ليس وسيلة مصادقة
            userAgentString = "$userAgentString KonouzApp/${BuildConfig.VERSION_NAME}"
            Http.webViewUserAgent = userAgentString
        }

        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(b.webView, false)
        }

        b.webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            handleDownload(url, userAgent, contentDisposition, mimeType)
        }

        b.webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val uri = request.url
                UrlPolicy.upgradeOwnHttp(uri)?.let {
                    view.loadUrl(it.toString())
                    return true
                }
                if (showPaymentResult(uri)) {
                    setPaymentFlow(false)
                    return true
                }
                val productId = productIdOf(uri)
                if (productId > 0 && !siteProductMode) {
                    // A book link of the website (home carousel, category page): the app's own book page.
                    startActivity(
                        Intent(this@MainActivity, ProductActivity::class.java)
                            .putExtra(ProductActivity.EXTRA_ID, productId)
                            .putExtra(ProductActivity.EXTRA_URL, uri.toString())
                    )
                    return true
                }
                val alias = productAliasOf(uri)
                if (alias != null && request.isForMainFrame && !siteProductMode && uri.toString() != passThroughUrl) {
                    openBookByAlias(alias, uri.toString())
                    return true
                }
                if (UrlPolicy.isOwn(uri)) {
                    setPaymentFlow(false) // back on the website: the payment flow is over
                    return false
                }
                if (UrlPolicy.isPaymentGateway(this@MainActivity, uri)) {
                    setPaymentFlow(true)
                    return false
                }
                if (ALLOW_ANY_HTTPS_DURING_PAYMENT && UrlPolicy.isCleanHttps(uri) && (paymentFlowActive() || isCheckoutRedirect(view, request))) {
                    setPaymentFlow(true)
                    return false
                }
                if (UrlPolicy.isAllowedExternal(uri)) openExternal(uri)
                return true // أي مخطط آخر (intent:، javascript:، file: ...) يُتجاهل
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                // The built-in error page is itself "loaded" (chrome-error://...): it must not clear our error screen.
                if (url.startsWith("chrome-error:")) return
                // A payment result reached without a navigation callback (e.g. a script redirect): hand it over too.
                if (showPaymentResult(android.net.Uri.parse(url))) {
                    view.stopLoading()
                    return
                }
                handledPaymentUrl = null // a normal page started: the same payment address may be handed over again later
                errorShown = false
                b.progress.visibility = View.VISIBLE
                b.offline.visibility = View.GONE
            }

            override fun onPageCommitVisible(view: WebView, url: String) {
                if (PaymentPageStyle.isPaymentPage(url)) PaymentPageStyle.apply(view)
                if (UrlPolicy.isOwnUrl(url)) CartPageStyle.apply(view)
                if (!errorShown) b.webView.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView, url: String) {
                if (errorShown) {
                    b.progress.visibility = View.GONE
                    b.swipe.isRefreshing = false
                    return
                }
                b.webView.visibility = View.VISIBLE
                classifyPage(view, url)
                if (PaymentPageStyle.isPaymentPage(url)) PaymentPageStyle.apply(view)
                if (UrlPolicy.isOwnUrl(url)) CartPageStyle.apply(view)
                if (returnToAccount && accountEntryIndex < 0) {
                    accountEntryIndex = view.copyBackForwardList().currentIndex
                }
                b.progress.visibility = View.GONE
                b.swipe.isRefreshing = false
                // لا سحب للتحديث أثناء السلة والدفع
                b.swipe.isEnabled = !isCheckoutUrl(url)
                syncNav(url)
                updateShareButton(url)
                if (launchCount >= 2) maybeAskNotificationPermission()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                // net::ERR_ABORTED is what a load we stopped ourselves (the payment hand-over) reports: not an outage.
                if (request.isForMainFrame && error.description?.toString()?.contains("ERR_ABORTED") != true) {
                    showError(R.string.offline_title, R.string.offline_message)
                }
            }

            override fun onReceivedHttpError(
                view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse
            ) {
                if (request.isForMainFrame && errorResponse.statusCode >= 500) {
                    showError(R.string.error_server_title, R.string.error_server_message)
                }
            }

            // لا نتجاوز أخطاء SSL أبدًا
            override fun onReceivedSslError(view: WebView, handler: SslErrorHandler, error: SslError) {
                handler.cancel()
                if (error.url == view.url) showError(R.string.error_ssl_title, R.string.error_ssl_message)
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // نعيد تشغيل الشاشة بدل أن ينهار التطبيق
                Toast.makeText(this@MainActivity, R.string.error_server_message, Toast.LENGTH_SHORT).show()
                finish()
                startActivity(Intent(this@MainActivity, MainActivity::class.java))
                return true
            }
        }

        b.webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView, newProgress: Int) {
                b.progress.progress = newProgress
            }

            override fun onShowFileChooser(
                webView: WebView,
                callback: ValueCallback<Array<Uri>>,
                params: FileChooserParams
            ): Boolean {
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                return try {
                    fileChooser.launch(params.createIntent())
                    true
                } catch (_: Exception) {
                    fileCallback = null // عند إرجاع false لا يجوز استدعاء callback
                    false
                }
            }
        }
    }

    /**
     * تنزيل الملفات (PDF، فواتير): فقط من https على الموقع. تُرسَل الكوكيز الحالية لأن الفواتير محمية بالجلسة.
     * روابط blob: وdata: غير مدعومة في هذه النسخة.
     */
    private fun handleDownload(url: String, userAgent: String?, contentDisposition: String?, mimeType: String?) {
        val uri = UrlPolicy.parse(url)
        if (uri == null || !UrlPolicy.isOwn(uri)) {
            if (uri != null && uri.scheme.equals("https", ignoreCase = true)) openExternal(uri)
            else Toast.makeText(this, R.string.download_unsupported, Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val name = URLUtil.guessFileName(url, contentDisposition, mimeType).replace(Regex("[\\\\/]"), "_")
            val mime = mimeType?.takeIf { it.isNotBlank() }
            val cookies = CookieManager.getInstance().getCookie(url)
            val req = DownloadManager.Request(uri)
            if (mime != null) req.setMimeType(mime)
            if (!cookies.isNullOrBlank()) req.addRequestHeader("Cookie", cookies)
            if (!userAgent.isNullOrBlank()) req.addRequestHeader("User-Agent", userAgent)
            req.setTitle(name)
            req.setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            if (Build.VERSION.SDK_INT >= 29) {
                req.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
            } else {
                // قبل أندرويد 10 مجلد التطبيق الخاص لتفادي إذن التخزين
                req.setDestinationInExternalFilesDir(this, Environment.DIRECTORY_DOWNLOADS, name)
            }
            getSystemService(DownloadManager::class.java).enqueue(req)
            Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show()
        } catch (_: Exception) {
            Toast.makeText(this, R.string.download_failed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun setupBottomNav() {
        b.bottomNav.setOnItemSelectedListener { item ->
            if (suppressNav) return@setOnItemSelectedListener true
            returnToAccount = false
            siteProductMode = false
            when (item.itemId) {
                R.id.nav_home -> loadFresh(HOME)
                R.id.nav_categories -> {
                    // Native categories page; the tab is not kept selected (the page behind does not change).
                    NavBar.open(this, Intent(this, CategoriesActivity::class.java))
                    return@setOnItemSelectedListener false
                }
                R.id.nav_authors -> {
                    // Native authors page; the tab is not kept selected (the page behind does not change).
                    NavBar.open(this, Intent(this, AuthorsActivity::class.java))
                    return@setOnItemSelectedListener false
                }
                R.id.nav_account -> {
                    // Native account centre; the tab is not kept selected (the page behind does not change).
                    NavBar.open(this, Intent(this, AccountActivity::class.java))
                    maybeAskNotificationPermission()
                    return@setOnItemSelectedListener false
                }
                R.id.nav_search -> {
                    // Opens the native search screen; the tab is not kept selected (the page behind does not change).
                    NavBar.open(this, Intent(this, CatalogActivity::class.java))
                    return@setOnItemSelectedListener false
                }
            }
            true
        }
        b.bottomNav.setOnItemReselectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> b.webView.loadUrl(HOME)
                R.id.nav_categories -> NavBar.open(this, Intent(this, CategoriesActivity::class.java))
                R.id.nav_authors -> NavBar.open(this, Intent(this, AuthorsActivity::class.java))
            }
        }
    }

    private fun syncNav(url: String) {
        val id = when {
            url.contains("/authors") -> R.id.nav_authors
            url.contains("/component/users") || url.contains("/contact") ||
                (url.contains("com_easystore") && ACCOUNT_VIEW.containsMatchIn(url)) -> R.id.nav_account
            url.trimEnd('/') == HOME.trimEnd('/') || url.trimEnd('/') in SITE_HOMES -> R.id.nav_home
            else -> return
        }
        if (b.bottomNav.selectedItemId != id) {
            suppressNav = true
            b.bottomNav.selectedItemId = id
            suppressNav = false
        }
    }

    /** زر المشاركة يظهر في صفحات الكتب والأقسام فقط. */
    private fun updateShareButton(url: String) {
        val hide = url.trimEnd('/') == HOME.trimEnd('/') ||
            url.contains("/authors") ||
            url.contains("/contact") ||
            url.contains("/component/users")
        b.fabShare.visibility = if (hide) View.GONE else View.VISIBLE
    }

    private fun shareCurrentPage() {
        val url = b.webView.url?.takeIf { UrlPolicy.isOwnUrl(it) } ?: return
        val title = b.webView.title.orEmpty()
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, getString(R.string.share_text, title, url))
        }
        startActivity(Intent.createChooser(send, getString(R.string.share)))
    }

    private fun openExternal(uri: Uri) {
        if (!UrlPolicy.isAllowedExternal(uri)) return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: Exception) { }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        b.webView.saveState(outState)
    }

    override fun onDestroy() {
        b.webView.removeCallbacks(showAgain)
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        b.webView.destroy()
        super.onDestroy()
    }
}
