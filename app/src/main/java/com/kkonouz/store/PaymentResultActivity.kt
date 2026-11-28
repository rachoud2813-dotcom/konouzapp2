package com.kkonouz.store

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.kkonouz.store.databinding.ActivityPaymentResultBinding
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.Locale

/**
 * Native result screen for the website's payment pages (".../component/easystore/payment?layout=success|cancel").
 * The address alone is NOT proof of payment (anyone can open such a link), so a "success" address is confirmed
 * against the order's payment status from the orders API before the screen says the payment succeeded:
 *  - cancel / failure address: failure screen (it claims nothing positive);
 *  - success address, signed in: "checking…", then success only if the order is paid, otherwise "not confirmed yet";
 *  - success address, not signed in (or the check fails): "not confirmed yet", with the website page one tap away.
 * Bank error text, authorisation number and invoice download or print stay on the website page.
 */
class PaymentResultActivity : AppCompatActivity() {

    private enum class State { SUCCESS, FAILED, PENDING, UNVERIFIED }

    private lateinit var b: ActivityPaymentResultBinding
    private var orderIdValue = 0
    private var guestTokenValue: String? = null
    private var pageUrlValue = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityPaymentResultBinding.inflate(layoutInflater)
        setContentView(b.root)

        val reportedSuccess = intent.getBooleanExtra(EXTRA_SUCCESS, false)
        val pageUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        val orderId = intent.getIntExtra(EXTRA_ORDER_ID, 0)

        orderIdValue = orderId
        pageUrlValue = pageUrl
        guestTokenValue = android.net.Uri.parse(pageUrl).getQueryParameter("guest_token")

        NavBar.setup(this, R.id.nav_account)
        setupReceiptActions()

        if (orderId > 0) {
            b.tvOrderNumber.text = "#$orderId"
        } else {
            b.cardSummary.visibility = View.GONE
        }

        b.btnOrders.setOnClickListener { startActivity(Intent(this, OrdersActivity::class.java)) }
        b.btnDetails.setOnClickListener { openDetails(pageUrl) }
        b.btnStore.setOnClickListener { goToStore() }
        b.btnBack.setOnClickListener { goToStore() }
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = goToStore()
        })

        // The secret token of a guest checkout travels in the return address; it proves the order to the server.
        val guestToken = android.net.Uri.parse(pageUrl).getQueryParameter("guest_token")
        val canCheck = orderId > 0 && (AuthRepository.isLoggedIn() || !guestToken.isNullOrEmpty())

        when {
            !reportedSuccess -> {
                render(State.FAILED)
                if (canCheck) loadDetails(orderId, guestToken, judge = false) // only to show the bank's reason
            }
            canCheck -> {
                render(State.PENDING)
                loadDetails(orderId, guestToken, judge = true)
            }
            else -> render(State.UNVERIFIED)
        }
    }

    private fun render(state: State) {
        val (picture, title, message, titleColor) = when (state) {
            State.SUCCESS -> Quad(R.drawable.ic_pay_success, R.string.payment_success_title, R.string.payment_success_message, R.color.nav_bar)
            State.FAILED -> Quad(R.drawable.ic_pay_failed, R.string.payment_failed_title, R.string.payment_failed_message, R.color.danger_text)
            State.PENDING -> Quad(R.drawable.ic_pay_pending, R.string.payment_pending_title, R.string.payment_pending_message, R.color.nav_bar)
            State.UNVERIFIED -> Quad(R.drawable.ic_pay_pending, R.string.payment_unverified_title, R.string.payment_unverified_message, R.color.nav_bar)
        }

        b.ivIllustration.setImageResource(picture)
        b.tvTitle.setText(title)
        b.tvTitle.setTextColor(getColor(titleColor))
        b.tvMessage.setText(message)

        val ok = state == State.SUCCESS
        b.tvOkLine.visibility = if (ok) View.VISIBLE else View.GONE
        b.receiptActions.visibility = if (ok) View.VISIBLE else View.GONE

        // "My orders" helps whenever the payment may have gone through; after a failure only the details matter.
        b.btnOrders.visibility = if (state == State.FAILED) View.GONE else View.VISIBLE
    }

    private data class Quad(val picture: Int, val title: Int, val message: Int, val titleColor: Int)

    private fun setupReceiptActions() {
        b.actDownload.setOnClickListener {
            try {
                ReceiptActions.download(this, orderIdValue, guestTokenValue)
                Toast.makeText(this, R.string.download_started, Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this, R.string.receipt_failed, Toast.LENGTH_SHORT).show()
            }
        }

        b.actPrint.setOnClickListener {
            Toast.makeText(this, R.string.receipt_busy, Toast.LENGTH_SHORT).show()
            lifecycleScope.launch {
                try {
                    ReceiptActions.print(this@PaymentResultActivity, ReceiptActions.fetchPdf(this@PaymentResultActivity, orderIdValue, guestTokenValue), orderIdValue)
                } catch (_: Exception) {
                    Toast.makeText(this@PaymentResultActivity, R.string.receipt_failed, Toast.LENGTH_LONG).show()
                }
            }
        }

        b.actEmail.setOnClickListener { askEmail() }
    }

    private fun askEmail() {
        val input = EditText(this).apply {
            hint = getString(R.string.receipt_email_hint)
            inputType = android.text.InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            textDirection = View.TEXT_DIRECTION_LTR
            setPadding(48, 32, 48, 32)
        }

        // A signed-in customer's own address is suggested.
        if (AuthRepository.isLoggedIn()) {
            lifecycleScope.launch {
                try {
                    val mail = ApiClient.get("account", auth = true).getJSONObject("data").str("email").orEmpty()
                    if (input.text.isNullOrEmpty()) input.setText(mail)
                } catch (_: Exception) {
                    // The customer types the address.
                }
            }
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.receipt_email_title)
            .setView(input)
            .setPositiveButton(R.string.receipt_email_send) { _, _ ->
                val email = input.text.toString().trim()

                if (!android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches()) {
                    Toast.makeText(this, R.string.receipt_email_invalid, Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }

                lifecycleScope.launch {
                    try {
                        val (ok, message) = ReceiptActions.sendEmail(orderIdValue, guestTokenValue, email)
                        Toast.makeText(this@PaymentResultActivity, message.ifEmpty { getString(if (ok) R.string.contact_sent else R.string.receipt_email_failed) }, Toast.LENGTH_LONG).show()
                    } catch (_: Exception) {
                        Toast.makeText(this@PaymentResultActivity, R.string.receipt_email_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    /** Signed-in customers read the order from their account; guests prove it with the token from the address. */
    private suspend fun fetchOrderData(orderId: Int, guestToken: String?): JSONObject? {
        if (AuthRepository.isLoggedIn()) {
            try {
                return ApiClient.get("orders/$orderId", auth = true).getJSONObject("data")
            } catch (_: Exception) {
                // Not the account's order (a guest order placed while signed in): try the token below.
            }
        }

        if (!guestToken.isNullOrEmpty()) {
            try {
                return ApiClient.get("payment/status", mapOf("order_id" to orderId.toString(), "guest_token" to guestToken))
                    .getJSONObject("data")
            } catch (_: Exception) {
                // Wrong token or the server is unreachable: the result stays "not confirmed".
            }
        }

        return null
    }

    /** Fills the summary card and, when [judge] is set, decides success / not confirmed from the real payment status. */
    private fun loadDetails(orderId: Int, guestToken: String?, judge: Boolean) {
        lifecycleScope.launch {
            val data = fetchOrderData(orderId, guestToken)

            if (data == null) {
                if (judge) render(State.UNVERIFIED)
                return@launch
            }

            val order = data.toOrder()
            val paid = order.paymentStatus.trim().equals("paid", ignoreCase = true)
            val md = data.str("satim_order_id").orEmpty()
            val shop = data.str("shop_order_number").orEmpty()
            val auth = data.str("authorization").orEmpty()
            val paidAt = data.str("paid_at").orEmpty()
            val method = data.str("payment_method_label").orEmpty()

            if (order.number.isNotEmpty()) b.tvOrderNumber.text = "#" + order.number

            fun show(row: View, text: android.widget.TextView, value: String) {
                if (value.isEmpty()) return
                text.text = value
                row.visibility = View.VISIBLE
            }

            show(b.rowMd, b.tvMd, md)
            show(b.rowShop, b.tvShop, shop)
            show(b.rowAuth, b.tvAuth, auth)
            show(b.rowDate, b.tvDate, paidAt.ifEmpty { order.created })
            show(b.rowMethod, b.tvMethod, method)

            if (order.total > 0) {
                // "1,650.0 DZD", the way the website's confirmation page shows the amount.
                val amount = String.format(Locale.US, "%,.1f", order.total)
                show(b.rowAmount, b.tvAmount, getString(R.string.order_total, amount, order.currency))
            }

            // The bank's own reason for a refusal (stored with the order by the payment plugin).
            val reason = data.str("payment_error").orEmpty()

            if (!paid && reason.isNotEmpty()) {
                b.tvReason.text = getString(R.string.payment_reason_title) + "\n" + reason
                b.tvReason.visibility = View.VISIBLE
            }

            // SATIM requires these fields on a successful payment's page. If the server did not send all of
            // them (older server, missing columns), the website's own confirmation page is shown instead.
            if (judge && paid && (md.isEmpty() || shop.isEmpty() || auth.isEmpty() || paidAt.isEmpty())) {
                openDetails(pageUrlValue)
                return@launch
            }

            if (judge) render(if (paid) State.SUCCESS else State.UNVERIFIED)
        }
    }

    private fun openDetails(pageUrl: String) {
        if (pageUrl.isEmpty()) return

        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra("url", pageUrl)
                .putExtra("allow_payment_page", true) // show the website page this time instead of this screen
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    private fun goToStore() {
        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra("url", AppUrls.HOME)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    companion object {
        /**
         * true: a successful payment shows this screen, which carries every field SATIM requires (order number,
         * SATIM order id, shop order number, authorisation number, date and time, amount, payment method) and the
         * receipt actions. If the server does not send them all, the website's confirmation page is shown instead.
         * false: always show the website's page.
         */
        const val NATIVE_SUCCESS = true

        const val EXTRA_URL = "payment_url"
        const val EXTRA_SUCCESS = "payment_success"
        const val EXTRA_ORDER_ID = "payment_order_id"
    }
}
