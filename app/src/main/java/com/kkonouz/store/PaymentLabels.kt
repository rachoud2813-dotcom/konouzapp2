package com.kkonouz.store

import android.content.Context

/** EasyStore's raw payment status shown in the app's language; unknown values are shown as they are. */
object PaymentLabels {
    fun of(context: Context, raw: String): String {
        val res = when (raw.trim().lowercase()) {
            "paid" -> R.string.payment_paid
            "unpaid" -> R.string.payment_unpaid
            "refunded" -> R.string.payment_refunded
            "partially_refunded" -> R.string.payment_partially_refunded
            "failed" -> R.string.payment_failed
            "pending" -> R.string.payment_pending
            else -> return raw
        }

        return context.getString(res)
    }
}
