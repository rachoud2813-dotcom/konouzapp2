package com.kkonouz.store

import android.graphics.Paint
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import com.kkonouz.store.databinding.ItemBookBinding

class BookAdapter(private val showHeart: Boolean = false, private val onClick: (Book) -> Unit) : RecyclerView.Adapter<BookAdapter.VH>() {

    private val items = mutableListOf<Book>()

    class VH(val b: ItemBookBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemBookBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val book = items[position]
        val b = holder.b

        b.ivHeart.visibility = if (showHeart) View.VISIBLE else View.GONE
        b.tvTitle.text = book.title
        b.tvCategory.text = book.category
        b.ivCover.load(book.cover) {
            placeholder(R.drawable.cover_placeholder)
            error(R.drawable.cover_placeholder)
        }

        b.tvOldPrice.paintFlags = b.tvOldPrice.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        b.tvOldPrice.visibility = View.GONE

        // Prices are shown exactly as EasyStore computed them. A price of 0 means "not priced yet": nothing is shown.
        when {
            !book.available -> {
                b.tvPrice.text = b.root.context.getString(R.string.book_unavailable)
                b.tvPrice.visibility = View.VISIBLE
            }
            book.price > 0 && book.salePriceText != null -> {
                b.tvPrice.text = book.salePriceText
                b.tvPrice.visibility = View.VISIBLE
                b.tvOldPrice.text = book.priceText
                b.tvOldPrice.paintFlags = b.tvOldPrice.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                b.tvOldPrice.visibility = View.VISIBLE
            }
            book.price > 0 && book.priceText != null -> {
                b.tvPrice.text = book.priceText
                b.tvPrice.visibility = View.VISIBLE
            }
            else -> b.tvPrice.visibility = View.GONE
        }

        b.root.setOnClickListener { onClick(book) }
    }

    fun clear() {
        val count = items.size
        items.clear()
        notifyItemRangeRemoved(0, count)
    }

    fun addAll(more: List<Book>) {
        val start = items.size
        items.addAll(more)
        notifyItemRangeInserted(start, more.size)
    }
}
