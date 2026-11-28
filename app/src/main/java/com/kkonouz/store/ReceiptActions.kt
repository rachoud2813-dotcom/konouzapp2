package com.kkonouz.store

import android.app.Activity
import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.webkit.CookieManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

/**
 * Receipt actions of the payment confirmation: download, print and send by e-mail. They use the website's own
 * receipt plugin (the same PDF the website offers): task payment.receiptPdf for the file, com_ajax for the e-mail.
 * The website decides who may see an order: a guest proves it with the token from the payment-return address, a
 * signed-in customer with the session cookie the app's WebView already holds.
 */
object ReceiptActions {
    private const val SITE = "https://kkonouz.com"

    fun pdfUrl(orderId: Int, guestToken: String?, mode: String): String {
        val builder = Uri.parse("$SITE/index.php").buildUpon()
            .appendQueryParameter("option", "com_easystore")
            .appendQueryParameter("task", "payment.receiptPdf")
            .appendQueryParameter("order_id", orderId.toString())

        if (!guestToken.isNullOrEmpty()) builder.appendQueryParameter("guest_token", guestToken)

        return builder.appendQueryParameter("mode", mode).build().toString()
    }

    private fun cookies(): String? = CookieManager.getInstance().getCookie(SITE)

    /** Saves the PDF to the device's Downloads with the system's download notification. */
    fun download(context: Context, orderId: Int, guestToken: String?) {
        val url = pdfUrl(orderId, guestToken, "download")
        val name = "receipt-$orderId.pdf"
        val request = DownloadManager.Request(Uri.parse(url))
            .setMimeType("application/pdf")
            .setTitle(name)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .addRequestHeader("User-Agent", Http.sessionUserAgent)

        cookies()?.takeIf { it.isNotBlank() }?.let { request.addRequestHeader("Cookie", it) }

        if (Build.VERSION.SDK_INT >= 29) {
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
        } else {
            request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, name)
        }

        context.getSystemService(DownloadManager::class.java).enqueue(request)
    }

    /** Fetches the PDF into the cache; fails unless the server really answered with a PDF. */
    suspend fun fetchPdf(context: Context, orderId: Int, guestToken: String?): File = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(pdfUrl(orderId, guestToken, "inline")).header("User-Agent", Http.sessionUserAgent)
        cookies()?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }

        Http.client.newCall(builder.build()).execute().use { response ->
            val type = response.header("Content-Type").orEmpty()

            if (!response.isSuccessful || !type.contains("pdf", ignoreCase = true)) {
                throw IOException("The server did not return a PDF (HTTP ${response.code}).")
            }

            val file = File(context.cacheDir, "receipt-$orderId.pdf")
            response.body!!.byteStream().use { input -> file.outputStream().use { output -> input.copyTo(output) } }
            file
        }
    }

    /** Opens Android's print dialog (printers, "Save as PDF", share) for the receipt file. */
    fun print(activity: Activity, file: File, orderId: Int) {
        val name = "receipt-$orderId"
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?, cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback, extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }

                callback.onLayoutFinished(
                    PrintDocumentInfo.Builder("$name.pdf")
                        .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                        .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                        .build(),
                    true
                )
            }

            override fun onWrite(
                pages: Array<out PageRange>?, destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output -> input.copyTo(output) }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }

        activity.getSystemService(PrintManager::class.java).print(name, adapter, null)
    }

    /** Asks the website's receipt plugin to e-mail the receipt. Returns (success, message from the site). */
    suspend fun sendEmail(orderId: Int, guestToken: String?, email: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val body = FormBody.Builder()
            .add("order_id", orderId.toString())
            .add("email", email)
            .apply { if (!guestToken.isNullOrEmpty()) add("guest_token", guestToken) }
            .build()
        val builder = Request.Builder()
            .url("$SITE/index.php?option=com_ajax&plugin=easystorereceipt&format=json")
            .post(body)
            .header("User-Agent", Http.sessionUserAgent)
        cookies()?.takeIf { it.isNotBlank() }?.let { builder.header("Cookie", it) }

        Http.client.newCall(builder.build()).execute().use { response ->
            val text = response.body?.string().orEmpty()

            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")

            // com_ajax wraps the plugin's JSON text in {"data":["{...}"]}; accept the bare form too.
            val outer = JSONObject(text)
            val inner = outer.optJSONArray("data")?.optString(0)?.takeIf { it.startsWith("{") }?.let { JSONObject(it) } ?: outer

            inner.optBoolean("success", false) to inner.optString("message", "")
        }
    }
}
