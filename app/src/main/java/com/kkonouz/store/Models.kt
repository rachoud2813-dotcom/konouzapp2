package com.kkonouz.store

import org.json.JSONObject

data class Book(
    val id: Int,
    val title: String,
    val price: Double,
    val priceText: String?,
    val salePriceText: String?,
    val cover: String?,
    val category: String,
    val url: String,
    val available: Boolean
)

data class Order(
    val id: Int,
    val number: String,
    val created: String,
    val status: String,
    val paymentStatus: String,
    val total: Double,
    val currency: String
)

data class Category(val id: Int, val title: String, val alias: String, val parentId: Int, val level: Int)

data class Author(val id: Int, val title: String, val alias: String, val image: String?, val booksCount: Int, val bio: String?)

/** Everything the native book page shows. [fields] are the book's specification rows (label to value). */
data class BookDetail(
    val book: Book,
    val gallery: List<String>,
    val descriptionHtml: String?,
    val descriptionText: String?,
    val authors: List<Author>,
    val fields: List<Pair<String, String>>,
    val isbn: String?,
    val categoryAlias: String?,
    val hasVariants: Boolean
)

data class PageResult<T>(val items: List<T>, val hasMore: Boolean)

/** org.json returns the text "null" for JSON null with optString; this returns a real null. */
fun JSONObject.str(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }

fun JSONObject.toBook(): Book = Book(
    id = optInt("id"),
    title = str("title") ?: "",
    price = optDouble("price", 0.0),
    priceText = str("price_formatted"),
    salePriceText = str("sale_price_formatted"),
    cover = str("cover"),
    category = optJSONObject("category")?.str("title") ?: "",
    url = str("url") ?: "",
    available = optBoolean("available", true)
)

fun JSONObject.toCategory(): Category = Category(
    id = optInt("id"),
    title = str("title") ?: "",
    alias = str("alias") ?: "",
    parentId = optInt("parent_id"),
    level = optInt("level")
)

fun JSONObject.toOrder(): Order = Order(
    id = optInt("id"),
    number = str("number") ?: optInt("id").toString(),
    created = (str("created") ?: "").take(10),
    status = str("order_status_label") ?: str("order_status") ?: "",
    paymentStatus = str("payment_status") ?: "",
    total = if (isNull("total")) 0.0 else optDouble("total", 0.0),
    currency = str("currency") ?: ""
)

fun JSONObject.toAuthor(): Author = Author(
    id = optInt("id"),
    title = str("title") ?: "",
    alias = str("alias") ?: "",
    image = str("image"),
    booksCount = optInt("books_count"),
    bio = str("bio")
)

fun JSONObject.toBookDetail(): BookDetail {
    val images = mutableListOf<String>()
    optJSONArray("gallery")?.let { array ->
        for (i in 0 until array.length()) array.optJSONObject(i)?.str("url")?.let { images.add(it) }
    }

    val authors = mutableListOf<Author>()
    optJSONArray("authors")?.let { array ->
        for (i in 0 until array.length()) array.optJSONObject(i)?.let { authors.add(it.toAuthor()) }
    }

    val fields = mutableListOf<Pair<String, String>>()
    optJSONArray("fields")?.let { array ->
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            val label = row.str("label").orEmpty()
            val value = row.str("value").orEmpty()
            if (label.isNotEmpty() && value.isNotEmpty()) fields.add(label to value)
        }
    }

    val book = toBook()

    return BookDetail(
        book = book,
        gallery = images.ifEmpty { listOfNotNull(book.cover) },
        descriptionHtml = str("description_html"),
        descriptionText = str("description_text"),
        authors = authors,
        fields = fields,
        isbn = str("isbn"),
        categoryAlias = optJSONObject("category")?.str("alias"),
        hasVariants = optBoolean("has_variants", false)
    )
}
