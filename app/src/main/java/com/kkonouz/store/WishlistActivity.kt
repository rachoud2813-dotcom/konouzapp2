package com.kkonouz.store

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.kkonouz.store.databinding.ActivityWishlistBinding
import kotlinx.coroutines.launch
import java.io.IOException

/** The signed-in customer's wishlist (read-only). Adding or removing a book is done on its page on the website. */
class WishlistActivity : AppCompatActivity() {

    private lateinit var b: ActivityWishlistBinding
    private val adapter = BookAdapter(showHeart = true) { book -> openBook(book) }

    private var page = 1
    private var hasMore = true
    private var loading = false

    private val loginLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == RESULT_OK) load(true) else finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityWishlistBinding.inflate(layoutInflater)
        setContentView(b.root)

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
        NavBar.setup(this, R.id.nav_account)
        b.btnBack.setOnClickListener { finish() }

        b.btnRetry.setOnClickListener { load(adapter.itemCount == 0) }

        if (AuthRepository.isLoggedIn()) load(true) else loginLauncher.launch(Intent(this, AuthWebActivity::class.java))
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
                val result = CatalogRepository.wishlist(page)
                adapter.addAll(result.items)
                hasMore = result.hasMore
                page += 1

                if (adapter.itemCount == 0) {
                    showMessage(R.string.wishlist_empty, false)
                }
            } catch (e: ApiException) {
                if (e.code == "session_expired" || e.code == "unauthorized") {
                    loginLauncher.launch(Intent(this@WishlistActivity, AuthWebActivity::class.java))
                } else {
                    showMessage(R.string.wishlist_error, true)
                }
            } catch (e: IOException) {
                showMessage(R.string.offline_message, true)
            } catch (e: Exception) {
                showMessage(R.string.wishlist_error, true)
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

    private fun openBook(book: Book) {
        startActivity(ProductActivity.intentFor(this, book))
    }
}
