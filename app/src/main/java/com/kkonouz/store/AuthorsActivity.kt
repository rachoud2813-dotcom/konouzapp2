package com.kkonouz.store

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kkonouz.store.databinding.ActivityAuthorsBinding
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Native authors page (the "authors" tab). Data comes from the public authors API; an author opens the
 * author page with the biography and the books. Purchases stay on the website, as everywhere in the app.
 */
class AuthorsActivity : AppCompatActivity() {

    private lateinit var b: ActivityAuthorsBinding
    private val adapter = AuthorAdapter { author -> openAuthor(author) }

    private var query = ""
    private var page = 1
    private var hasMore = true
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityAuthorsBinding.inflate(layoutInflater)
        setContentView(b.root)

        val manager = GridLayoutManager(this, 3)
        b.list.layoutManager = manager
        b.list.adapter = adapter
        b.list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && manager.findLastVisibleItemPosition() >= adapter.itemCount - 6) {
                    load(false)
                }
            }
        })

        b.etSearch.setOnEditorActionListener { view, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                query = view.text.toString().trim()
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(view.windowToken, 0)
                load(true)
                true
            } else {
                false
            }
        }

        NavBar.setup(this, R.id.nav_authors)
        b.btnRetry.setOnClickListener { load(adapter.itemCount == 0) }

        load(true)
    }

    private fun load(reset: Boolean) {
        if (loading) return

        if (reset) {
            page = 1
            hasMore = true
            adapter.clear()
        }

        if (!hasMore) return

        loading = true
        b.messageBox.visibility = View.GONE
        b.progress.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                val result = CatalogRepository.authors(query, page)
                adapter.addAll(result.items)
                hasMore = result.hasMore
                page += 1

                if (adapter.itemCount == 0) {
                    showMessage(R.string.authors_empty, false)
                }
            } catch (e: IOException) {
                showMessage(if (e is ApiException) R.string.authors_error else R.string.offline_message, true)
            } catch (e: Exception) {
                showMessage(R.string.authors_error, true)
            } finally {
                loading = false
                b.progress.visibility = View.GONE
            }
        }
    }

    private fun showMessage(textRes: Int, canRetry: Boolean) {
        b.tvMessage.text = getString(textRes) + ApiClient.failureNote()
        b.btnRetry.visibility = if (canRetry) View.VISIBLE else View.GONE
        b.messageBox.visibility = View.VISIBLE
    }

    private fun openAuthor(author: Author) {
        // A normal start (no finish): Back returns to the authors list.
        startActivity(
            Intent(this, AuthorActivity::class.java)
                .putExtra(AuthorActivity.EXTRA_ID, author.id)
                .putExtra(AuthorActivity.EXTRA_TITLE, author.title)
                .putExtra(AuthorActivity.EXTRA_ALIAS, author.alias)
                .putExtra(AuthorActivity.EXTRA_IMAGE, author.image)
                .putExtra(AuthorActivity.EXTRA_COUNT, author.booksCount)
        )
    }
}
