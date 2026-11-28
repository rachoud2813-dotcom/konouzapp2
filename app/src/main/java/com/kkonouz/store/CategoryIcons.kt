package com.kkonouz.store

/**
 * The 16 top-level categories and their bundled SVG icons (assets/category-icons).
 * Keys are the real category aliases returned by the API. A category without an icon gets a generic one.
 */
object CategoryIcons {
    private val byAlias = mapOf(
        "anthropology" to "anthropology",
        "architecture-archaeology" to "architecture",
        "information-communication" to "communication",
        "economics" to "economics",
        "history-biographies" to "history",
        "islamic-studies" to "islamic",
        "law" to "law",
        "linguistics" to "linguistics",
        "literature-novel" to "literature",
        "medicine-pharmacy" to "medicine",
        "teaching-method" to "pedagogy",
        "philosophy" to "philosophy",
        "politics" to "politics",
        "psychology" to "psychology",
        "natural-science" to "science",
        "sociology" to "sociology"
    )

    fun uriFor(alias: String): String? =
        byAlias[alias]?.let { "file:///android_asset/category-icons/$it.svg" }
}
