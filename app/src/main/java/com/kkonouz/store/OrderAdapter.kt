package com.kkonouz.store

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import com.kkonouz.store.databinding.ItemOrderBinding

class OrderAdapter : RecyclerView.Adapter<OrderAdapter.VH>() {

    private val items = mutableListOf<Order>()

    class VH(val b: ItemOrderBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemOrderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val order = items[position]
        val b = holder.b
        val context = b.root.context

        b.tvNumber.text = context.getString(R.string.order_number, order.number)
        b.tvMeta.text = listOf(order.created, order.status).filter { it.isNotEmpty() }.joinToString(" • ")

        val pay = PaymentLabels.of(context, order.paymentStatus)
        b.tvPay.text = pay
        b.tvPay.visibility = if (pay.isEmpty()) View.GONE else View.VISIBLE
        val (background, color) = when (order.paymentStatus.trim().lowercase()) {
            "paid" -> R.drawable.bg_pill_ok to R.color.ok_text
            "unpaid", "pending", "failed" -> R.drawable.bg_pill_warn to R.color.warn_text
            else -> R.drawable.bg_pill_neutral to R.color.brand
        }
        b.tvPay.setBackgroundResource(background)
        b.tvPay.setTextColor(androidx.core.content.ContextCompat.getColor(context, color))

        if (order.total > 0) {
            b.tvTotal.text = context.getString(R.string.order_total, String.format(java.util.Locale.getDefault(), "%.0f", order.total), order.currency)
            b.tvTotal.visibility = View.VISIBLE
        } else {
            b.tvTotal.visibility = View.GONE
        }
    }

    fun clear() {
        val count = items.size
        items.clear()
        notifyItemRangeRemoved(0, count)
    }

    fun addAll(more: List<Order>) {
        val start = items.size
        items.addAll(more)
        notifyItemRangeInserted(start, more.size)
    }
}
