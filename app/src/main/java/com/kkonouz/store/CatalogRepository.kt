package com.kkonouz.store

object CatalogRepository {
    /** Public catalog. A query of 2+ characters uses the search endpoint, otherwise the full list. */
    suspend fun books(query: String, page: Int, category: String? = null, author: String? = null): PageResult<Book> {
        val params = mutableMapOf("page" to page.toString(), "per_page" to "20")

        // EasyStore filters by category alias; its own model includes the sub-categories.
        if (!category.isNullOrEmpty()) {
            params["category"] = category
        }

        // Books of one author: the server matches the author's alias (tag first, EasyStore brand as a fallback).
        if (!author.isNullOrEmpty()) {
            params["author"] = author
        }

        val response = if (query.length >= 2) {
            params["q"] = query
            ApiClient.get("search", params)
        } else {
            ApiClient.get("books", params)
        }
        return parse(response) { it.toBook() }
    }

    /** The full published category tree (ROOT is not included); the app builds two levels from it. */
    suspend fun categories(): List<Category> {
        val data = ApiClient.get("categories").optJSONArray("data") ?: return emptyList()
        val list = ArrayList<Category>()

        for (i in 0 until data.length()) {
            data.optJSONObject(i)?.toCategory()?.let { if (it.alias.isNotEmpty()) list.add(it) }
        }

        return list
    }

    /** Authors that have at least one published book. A query of 1+ characters filters by name. */
    suspend fun authors(query: String, page: Int): PageResult<Author> {
        val params = mutableMapOf("page" to page.toString(), "per_page" to "30")

        if (query.isNotEmpty()) {
            params["q"] = query
        }

        return parse(ApiClient.get("authors", params)) { it.toAuthor() }
    }

    suspend fun book(id: Int): BookDetail = ApiClient.get("books/$id").getJSONObject("data").toBookDetail()

    suspend fun author(id: Int): Author? = ApiClient.get("authors/$id").optJSONObject("data")?.toAuthor()

    suspend fun wishlist(page: Int): PageResult<Book> {
        val response = ApiClient.get("wishlist", mapOf("page" to page.toString(), "per_page" to "20"), auth = true)
        return parse(response) { it.toBook() }
    }

    suspend fun orders(page: Int): PageResult<Order> {
        val response = ApiClient.get("orders", mapOf("page" to page.toString(), "per_page" to "20"), auth = true)
        return parse(response) { it.toOrder() }
    }

    private fun <T> parse(response: org.json.JSONObject, map: (org.json.JSONObject) -> T): PageResult<T> {
        val data = response.optJSONArray("data")
        val items = ArrayList<T>()

        if (data != null) {
            for (i in 0 until data.length()) {
                data.optJSONObject(i)?.let { items.add(map(it)) }
            }
        }

        return PageResult(items, response.optJSONObject("meta")?.optBoolean("has_more", false) ?: false)
    }
}
