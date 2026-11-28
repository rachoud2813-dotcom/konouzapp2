package com.kkonouz.store

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import com.kkonouz.store.databinding.ActivityCategoriesBinding
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Native categories page (replaces the old pop-up list). Cards use the real category tree from the API:
 * top-level categories with their bundled icon; a category that has sub-categories opens them in the same
 * page; a leaf opens its books in the native catalog screen. Back goes sub-categories -> categories -> out.
 */
class CategoriesActivity : AppCompatActivity() {

    private lateinit var b: ActivityCategoriesBinding
    private val adapter = CategoryAdapter { onItem(it) }

    private var all: List<Category> = emptyList()

    private val backToTop = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            showTop()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityCategoriesBinding.inflate(layoutInflater)
        setContentView(b.root)

        b.list.layoutManager = GridLayoutManager(this, 3)
        b.list.adapter = adapter
        onBackPressedDispatcher.addCallback(this, backToTop)

        NavBar.setup(this, R.id.nav_categories)

        b.btnBack.setOnClickListener { showTop() }
        b.btnRetry.setOnClickListener { load() }

        load()
    }

    private fun load() {
        b.messageBox.visibility = View.GONE
        b.progress.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                all = CatalogRepository.categories()

                if (all.isEmpty()) {
                    showMessage(R.string.catalog_empty, false)
                } else {
                    showTop()
                }
            } catch (e: IOException) {
                showMessage(if (e is ApiException) R.string.categories_error else R.string.offline_message, true)
            } catch (e: Exception) {
                showMessage(R.string.categories_error, true)
            } finally {
                b.progress.visibility = View.GONE
            }
        }
    }

    private fun childrenOf(parent: Category): List<Category> = all.filter { it.parentId == parent.id }

    private fun showTop() {
        backToTop.isEnabled = false
        b.btnBack.visibility = View.GONE
        b.tvTitle.setText(R.string.categories)

        val top = all.filter { it.level == 1 }.ifEmpty { all.filter { it.parentId == 0 || it.level <= 1 } }

        adapter.submit(top.map { category ->
            CategoryItem(category, category.title, CategoryIcons.uriFor(category.alias), childrenOf(category).isNotEmpty())
        })
        b.list.scrollToPosition(0)
    }

    private fun showChildren(parent: Category) {
        backToTop.isEnabled = true
        b.btnBack.visibility = View.VISIBLE
        b.tvTitle.text = parent.title

        // Sub-categories have no icon of their own: they use their parent's.
        val icon = CategoryIcons.uriFor(parent.alias)
        val items = ArrayList<CategoryItem>()
        items.add(CategoryItem(parent, getString(R.string.category_all_books), icon, false))
        childrenOf(parent).forEach { items.add(CategoryItem(it, it.title, icon, false)) }

        adapter.submit(items)
        b.list.scrollToPosition(0)
    }

    private fun onItem(item: CategoryItem) {
        if (item.drill) {
            showChildren(item.category)
        } else {
            startActivity(
                Intent(this, CatalogActivity::class.java)
                    .putExtra(CatalogActivity.EXTRA_CATEGORY_ALIAS, item.category.alias)
                    .putExtra(CatalogActivity.EXTRA_CATEGORY_TITLE, item.category.title)
            )
        }
    }

    private fun showMessage(textRes: Int, canRetry: Boolean) {
        b.tvMessage.text = getString(textRes) + ApiClient.failureNote()
        b.btnRetry.visibility = if (canRetry) View.VISIBLE else View.GONE
        b.messageBox.visibility = View.VISIBLE
    }
}
