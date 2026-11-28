package com.kkonouz.store

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kkonouz.store.databinding.ActivityCatalogBinding
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Native browse/search over the public catalog API. A book opens on the website (WebView), where cart and
 * checkout stay: this screen never handles purchases.
 */
class CatalogActivity : AppCompatActivity() {

    private lateinit var b: ActivityCatalogBinding
    private val adapter = BookAdapter { book -> openBook(book) }

    private var categoryAlias: String? = null

    /** True when opened for one category from the categories page (its tab is "categories", not "search"). */
    val isCategoryView: Boolean get() = categoryAlias != null
    private var query = ""
    private var page = 1
    private var hasMore = true
    private var loading = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityCatalogBinding.inflate(layoutInflater)
        setContentView(b.root)

        // Opened from the categories page: show only that category's books (sub-categories included).
        categoryAlias = intent.getStringExtra(EXTRA_CATEGORY_ALIAS)?.takeIf { it.isNotEmpty() }
        intent.getStringExtra(EXTRA_CATEGORY_TITLE)?.takeIf { it.isNotEmpty() }?.let {
            b.tvTitle.text = it
            b.tvTitle.visibility = View.VISIBLE
        }

        b.list.layoutManager = LinearLayoutManager(this)
        b.list.adapter = adapter
        b.list.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val manager = recyclerView.layoutManager as LinearLayoutManager
                if (dy > 0 && manager.findLastVisibleItemPosition() >= adapter.itemCount - 4) {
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

        NavBar.setup(this, if (categoryAlias != null) R.id.nav_categories else R.id.nav_search)

        b.btnOrders.setOnClickListener { startActivity(Intent(this, OrdersActivity::class.java)) }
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
                val result = CatalogRepository.books(query, page, categoryAlias)
                adapter.addAll(result.items)
                hasMore = result.hasMore
                page += 1

                if (adapter.itemCount == 0) {
                    showMessage(R.string.catalog_empty, false)
                }
            } catch (e: IOException) {
                showMessage(if (e is ApiException) R.string.catalog_error else R.string.offline_message, true)
            } catch (e: Exception) {
                showMessage(R.string.catalog_error, true)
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

    companion object {
        const val EXTRA_CATEGORY_ALIAS = "category_alias"
        const val EXTRA_CATEGORY_TITLE = "category_title"
    }

    private fun openBook(book: Book) {
        startActivity(ProductActivity.intentFor(this, book))
    }
}
