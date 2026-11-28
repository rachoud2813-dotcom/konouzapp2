package com.kkonouz.store

import android.content.Intent
import android.graphics.Paint
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.text.HtmlCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.PagerSnapHelper
import androidx.recyclerview.widget.RecyclerView
import coil.load
import coil.transform.CircleCropTransformation
import com.kkonouz.store.databinding.ActivityProductBinding
import com.kkonouz.store.databinding.ItemAuthorRowBinding
import com.kkonouz.store.databinding.ItemProductImageBinding
import com.kkonouz.store.databinding.ItemSpecRowBinding
import kotlinx.coroutines.launch
import java.io.IOException

/**
 * Native book page: pictures (swipe), title, authors, category, price and availability, the specification rows
 * (the product's custom fields) and the description. Adding to the cart and paying stay on the website's own book
 * page, one tap away: the website owns the cart, stock rules and checkout.
 */
class ProductActivity : AppCompatActivity() {

    private lateinit var b: ActivityProductBinding
    private var bookUrl = ""
    private var bookTitle = ""
    private var available = true
    private var hasVariants = false
    private var adding = false
    private var categoryAlias: String? = null
    private var categoryTitle = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        b = ActivityProductBinding.inflate(layoutInflater)
        setContentView(b.root)

        NavBar.setup(this, R.id.nav_categories)
        b.btnBack.setOnClickListener { finish() }
        b.btnRetry.setOnClickListener { load() }
        b.btnBuy.setOnClickListener { buy() }
        b.tvCategory.setOnClickListener { openCategory() }
        b.btnSite.setOnClickListener { openOnSite() }
        b.btnShare.setOnClickListener { share() }

        // What the list already knows is shown at once; the rest arrives from the API.
        bookTitle = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        bookUrl = intent.getStringExtra(EXTRA_URL).orEmpty()
        b.tvTitle.text = bookTitle
        intent.getStringExtra(EXTRA_COVER)?.let { showGallery(listOf(it)) }

        load()
    }

    private fun load() {
        val id = intent.getIntExtra(EXTRA_ID, 0)

        if (id <= 0) {
            showMessage(R.string.product_error)
            return
        }

        b.messageBox.visibility = View.GONE
        b.progress.visibility = View.VISIBLE

        lifecycleScope.launch {
            try {
                render(CatalogRepository.book(id))
            } catch (e: IOException) {
                showMessage(if (e is ApiException) R.string.product_error else R.string.offline_message)
            } catch (e: Exception) {
                showMessage(R.string.product_error)
            } finally {
                b.progress.visibility = View.GONE
            }
        }
    }

    private fun showMessage(textRes: Int) {
        b.tvMessage.text = getString(textRes) + ApiClient.failureNote()
        b.messageBox.visibility = View.VISIBLE
    }

    private fun render(detail: BookDetail) {
        val book = detail.book
        bookTitle = book.title
        if (book.url.isNotEmpty()) bookUrl = book.url
        available = book.available
        hasVariants = detail.hasVariants
        categoryAlias = detail.categoryAlias
        categoryTitle = book.category

        b.tvTitle.text = book.title
        showGallery(detail.gallery)

        b.tvCategory.text = book.category
        b.tvCategory.visibility = if (book.category.isEmpty()) View.GONE else View.VISIBLE
        b.tvCategory.isClickable = !detail.categoryAlias.isNullOrEmpty()

        // Price: the sale price is the price, the regular one is struck through next to it.
        val sale = book.salePriceText
        val shown = sale ?: book.priceText

        b.tvPrice.text = shown
        b.tvPrice.visibility = if (shown.isNullOrEmpty()) View.GONE else View.VISIBLE
        b.tvOldPrice.text = book.priceText
        b.tvOldPrice.paintFlags = b.tvOldPrice.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        b.tvOldPrice.visibility = if (sale != null && !book.priceText.isNullOrEmpty()) View.VISIBLE else View.GONE

        b.tvStock.setText(if (available) R.string.product_available else R.string.product_unavailable)
        b.tvStock.setBackgroundResource(if (available) R.drawable.bg_pill_ok else R.drawable.bg_pill_warn)
        b.tvStock.setTextColor(ContextCompat.getColor(this, if (available) R.color.ok_text else R.color.danger_text))
        b.tvStock.visibility = View.VISIBLE

        showAuthors(detail.authors)
        // The ISBN comes first, as on the website page, then the specification rows.
        val rows = listOfNotNull(detail.isbn?.let { getString(R.string.product_isbn) to it }) + detail.fields
        showSpecs(rows)
        showAbout(detail)

        // A book with variants needs a choice (edition, size...) that only the website's page offers.
        b.btnBuy.setText(
            when {
                !available -> R.string.product_buy_unavailable
                hasVariants -> R.string.product_buy
                else -> R.string.product_add_to_cart
            }
        )
        b.btnBuy.alpha = if (available) 1f else 0.5f
    }

    private fun showGallery(urls: List<String>) {
        val manager = LinearLayoutManager(this, RecyclerView.HORIZONTAL, false)
        b.gallery.layoutManager = manager
        b.gallery.adapter = GalleryAdapter(urls)

        if (b.gallery.onFlingListener == null) PagerSnapHelper().attachToRecyclerView(b.gallery)

        b.tvPager.visibility = if (urls.size > 1) View.VISIBLE else View.GONE
        b.tvPager.text = "1 / ${urls.size}"
        b.gallery.clearOnScrollListeners()
        b.gallery.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                val position = manager.findFirstCompletelyVisibleItemPosition()
                if (position >= 0) b.tvPager.text = "${position + 1} / ${urls.size}"
            }
        })
    }

    private class GalleryAdapter(private val urls: List<String>) : RecyclerView.Adapter<GalleryAdapter.VH>() {
        class VH(val b: ItemProductImageBinding) : RecyclerView.ViewHolder(b.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
            VH(ItemProductImageBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun getItemCount(): Int = urls.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            holder.b.root.load(urls[position]) {
                placeholder(R.drawable.cover_placeholder)
                error(R.drawable.cover_placeholder)
            }
        }
    }

    private fun showAuthors(authors: List<Author>) {
        b.authorsBox.removeAllViews()
        b.cardAuthors.visibility = if (authors.isEmpty()) View.GONE else View.VISIBLE

        authors.forEach { author ->
            val row = ItemAuthorRowBinding.inflate(LayoutInflater.from(this), b.authorsBox, false)
            row.tvName.text = author.title
            row.ivAuthor.load(author.image) {
                placeholder(R.drawable.author_placeholder)
                error(R.drawable.author_placeholder)
                transformations(CircleCropTransformation())
            }
            row.root.setOnClickListener {
                startActivity(
                    Intent(this, AuthorActivity::class.java)
                        .putExtra(AuthorActivity.EXTRA_ID, author.id)
                        .putExtra(AuthorActivity.EXTRA_TITLE, author.title)
                        .putExtra(AuthorActivity.EXTRA_ALIAS, author.alias)
                        .putExtra(AuthorActivity.EXTRA_IMAGE, author.image)
                        .putExtra(AuthorActivity.EXTRA_COUNT, author.booksCount)
                )
            }
            b.authorsBox.addView(row.root)
        }
    }

    private fun showSpecs(fields: List<Pair<String, String>>) {
        b.specsBox.removeAllViews()
        b.cardSpecs.visibility = if (fields.isEmpty()) View.GONE else View.VISIBLE

        fields.forEach { (label, value) ->
            val row = ItemSpecRowBinding.inflate(LayoutInflater.from(this), b.specsBox, false)
            row.tvLabel.text = label
            row.tvValue.text = value
            row.ivIcon.setImageResource(specIcon(label))
            b.specsBox.addView(row.root)
        }
    }

    /** The icon is chosen from the field's name (Arabic, French or English); unknown fields get a neutral one. */
    private fun specIcon(label: String): Int {
        val text = label.lowercase()
        fun has(vararg words: String) = words.any { text.contains(it) }

        return when {
            has("isbn", "الرقم الدولي", "الترقيم", "ردمك") -> R.drawable.ic_spec_isbn
            has("لغة", "اللغة", "language", "langue") -> R.drawable.ic_spec_language
            has("صفحة", "صفحات", "page") -> R.drawable.ic_spec_pages
            has("طباعة", "لون", "impression", "couleur", "print") -> R.drawable.ic_print
            has("غلاف", "تجليد", "ورق", "نوع", "reliure", "binding", "cover") -> R.drawable.ic_spec_binding
            has("مقاس", "حجم", "أبعاد", "ابعاد", "قياس", "dimension", "format", "taille", "size") -> R.drawable.ic_spec_size
            else -> R.drawable.ic_spec_info
        }
    }

    private fun showAbout(detail: BookDetail) {
        val html = detail.descriptionHtml.orEmpty().trim()
        val text = detail.descriptionText.orEmpty().trim()

        // The server already cleaned the HTML down to paragraphs, lists, emphasis and headings.
        val body = if (html.isNotEmpty()) {
            HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT).toString().trim().let {
                if (it.isNotEmpty()) HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_COMPACT) else text
            }
        } else {
            text
        }

        if (body.isEmpty()) {
            b.cardAbout.visibility = View.GONE
        } else {
            b.tvAbout.text = body
            b.cardAbout.visibility = View.VISIBLE
        }
    }

    /** The website's own book page: add to cart, quantity and payment happen there. The WebView is told not to hand it back. */
    private fun openOnSite() {
        if (!UrlPolicy.isOwnUrl(bookUrl)) return

        startActivity(
            Intent(this, MainActivity::class.java)
                .putExtra("url", bookUrl)
                .putExtra("allow_product_page", true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
        finish()
    }

    private fun buy() {
        if (!available || adding) return

        if (hasVariants) {
            openOnSite()
            return
        }

        val id = intent.getIntExtra(EXTRA_ID, 0)
        if (id <= 0) return

        adding = true
        b.btnBuy.setText(R.string.product_adding)
        b.btnBuy.alpha = 0.7f

        lifecycleScope.launch {
            when (val result = CartApi.add(id)) {
                is CartApi.Result.Added -> {
                    // Straight to the cart, in the shopping screen (same session, so it holds the book).
                    android.widget.Toast.makeText(this@ProductActivity, R.string.product_added, android.widget.Toast.LENGTH_SHORT).show()
                    startActivity(
                        Intent(this@ProductActivity, MainActivity::class.java)
                            .putExtra("url", CartApi.CART_URL)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    )
                    finish()
                }
                is CartApi.Result.Failed -> {
                    adding = false
                    b.btnBuy.setText(R.string.product_add_to_cart)
                    b.btnBuy.alpha = 1f
                    android.widget.Toast.makeText(
                        this@ProductActivity,
                        result.message ?: getString(R.string.product_add_failed),
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    /** The category pill opens that category's books (sub-categories included), like the categories page does. */
    private fun openCategory() {
        val alias = categoryAlias ?: return

        startActivity(
            Intent(this, CatalogActivity::class.java)
                .putExtra(CatalogActivity.EXTRA_CATEGORY_ALIAS, alias)
                .putExtra(CatalogActivity.EXTRA_CATEGORY_TITLE, categoryTitle)
        )
    }

    private fun share() {
        if (bookUrl.isEmpty()) return

        startActivity(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND)
                    .setType("text/plain")
                    .putExtra(Intent.EXTRA_SUBJECT, bookTitle)
                    .putExtra(Intent.EXTRA_TEXT, "$bookTitle\n$bookUrl"),
                getString(R.string.product_share)
            )
        )
    }

    companion object {
        const val EXTRA_ID = "product_id"
        const val EXTRA_TITLE = "product_title"
        const val EXTRA_COVER = "product_cover"
        const val EXTRA_URL = "product_url"

        /** Opens the native page for a book from any list. */
        fun intentFor(context: android.content.Context, book: Book): Intent =
            Intent(context, ProductActivity::class.java)
                .putExtra(EXTRA_ID, book.id)
                .putExtra(EXTRA_TITLE, book.title)
                .putExtra(EXTRA_COVER, book.cover)
                .putExtra(EXTRA_URL, book.url)
    }
}
