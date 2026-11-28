package com.kkonouz.store

import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import com.kkonouz.store.databinding.ActivityAuthorBinding
import com.kkonouz.store.databinding.ItemAuthorHeaderBinding
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * One author: photo, name, biography and the author's books (paged). The header scrolls with the list.
 * A book opens on the website, like in the catalog screen.
 */
class AuthorActivity : AppCompatActivity() {

    private lateinit var b: ActivityAuthorBinding
    private val books = BookAdapter { book -> openBook(book) }
    private lateinit var header: HeaderAdapter

    private var page = 1
    private var hasMore = true
    private var loading = false
    private var alias = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityAuthorBinding.inflate(layoutInflater)
        setContentView(b.root)

        val id = intent.getIntExtra(EXTRA_ID, 0)
        alias = intent.getStringExtra(EXTRA_ALIAS) ?: ""
        header = HeaderAdapter(
            Author(
                id = id,
                title = intent.getStringExtra(EXTRA_TITLE) ?: "",
                alias = alias,
                image = intent.getStringExtra(EXTRA_IMAGE),
                booksCount = intent.getIntExtra(EXTRA_COUNT, 0),
                bio = null
            )
        )

        val manager = LinearLayoutManager(this)
        b.list.layoutManager = manager
        b.list.adapter = ConcatAdapter(header, books)
        b.list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && manager.findLastVisibleItemPosition() >= books.itemCount - 3) {
                    loadBooks()
                }
            }
        })

        NavBar.setup(this, R.id.nav_authors)
        b.btnBack.setOnClickListener { finish() }
        b.btnRetry.setOnClickListener { loadBooks() }

        // The biography is only in the detail call; the list already gave the name, photo and count.
        if (id > 0) {
            lifecycleScope.launch {
                try {
                    CatalogRepository.author(id)?.let { header.update(it) }
                } catch (_: Exception) {
                    // The page still works without the biography.
                }
            }
        }

        loadBooks()
    }

    private fun loadBooks() {
        if (loading || !hasMore || alias.isEmpty()) return

        loading = true
        b.messageBox.visibility = View.GONE
        b.progress.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                val result = CatalogRepository.books("", page, null, alias)
                books.addAll(result.items)
                hasMore = result.hasMore
                page += 1
                header.setNoBooks(books.itemCount == 0)
            } catch (e: IOException) {
                showMessage(if (e is ApiException) R.string.catalog_error else R.string.offline_message)
            } catch (e: Exception) {
                showMessage(R.string.catalog_error)
            } finally {
                loading = false
                b.progress.visibility = View.GONE
            }
        }
    }

    private fun showMessage(textRes: Int) {
        b.tvMessage.text = getString(textRes) + ApiClient.failureNote()
        b.btnRetry.visibility = View.VISIBLE
        b.messageBox.visibility = View.VISIBLE
    }

    private fun openBook(book: Book) {
        startActivity(ProductActivity.intentFor(this, book))
    }

    /** One-row adapter holding the author's photo, name, count and biography at the top of the list. */
    private class HeaderAdapter(private var author: Author) : RecyclerView.Adapter<HeaderAdapter.VH>() {
        private var noBooks = false

        class VH(val b: ItemAuthorHeaderBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(ItemAuthorHeaderBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount(): Int = 1

        override fun onBindViewHolder(holder: VH, position: Int) {
            val b = holder.b
            val context = b.root.context

            b.tvName.text = author.title
            b.tvCount.text = context.getString(R.string.author_books_count, author.booksCount)
            b.ivAuthor.load(author.image) {
                placeholder(R.drawable.author_placeholder)
                error(R.drawable.author_placeholder)
                transformations(CircleCropTransformation())
            }

            val hasBio = !author.bio.isNullOrEmpty()
            b.tvBio.text = author.bio
            b.tvBio.visibility = if (hasBio) View.VISIBLE else View.GONE
            b.tvAboutTitle.visibility = if (hasBio) View.VISIBLE else View.GONE
            b.tvBooksTitle.setText(if (noBooks) R.string.author_no_books else R.string.author_books_title)
        }

        fun update(newAuthor: Author) {
            // Keep the list's name/photo if the detail call returned less.
            author = newAuthor.copy(image = newAuthor.image ?: author.image)
            notifyItemChanged(0)
        }

        fun setNoBooks(value: Boolean) {
            if (noBooks != value) {
                noBooks = value
                notifyItemChanged(0)
            }
        }
    }

    companion object {
        const val EXTRA_ID = "author_id"
        const val EXTRA_TITLE = "author_title"
        const val EXTRA_ALIAS = "author_alias"
        const val EXTRA_IMAGE = "author_image"
        const val EXTRA_COUNT = "author_count"
    }
}
