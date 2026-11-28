package com.kkonouz.store

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import com.kkonouz.store.databinding.ItemAuthorBinding

/** Authors as round photos with the name and the number of books. */
class AuthorAdapter(private val onClick: (Author) -> Unit) : RecyclerView.Adapter<AuthorAdapter.VH>() {

    private val items = mutableListOf<Author>()

    class VH(val b: ItemAuthorBinding) : RecyclerView.ViewHolder(b.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(ItemAuthorBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun getItemCount(): Int = items.size

    override fun onBindViewHolder(holder: VH, position: Int) {
        val author = items[position]
        val b = holder.b

        b.tvName.text = author.title
        b.tvCount.text = b.root.context.getString(R.string.author_books_count, author.booksCount)
        b.ivAuthor.load(author.image) {
            placeholder(R.drawable.author_placeholder)
            error(R.drawable.author_placeholder)
            transformations(CircleCropTransformation())
        }
        b.root.setOnClickListener { onClick(author) }
    }

    fun clear() {
        val count = items.size
        items.clear()
        notifyItemRangeRemoved(0, count)
    }

    fun addAll(more: List<Author>) {
        val start = items.size
        items.addAll(more)
        notifyItemRangeInserted(start, more.size)
    }
}
