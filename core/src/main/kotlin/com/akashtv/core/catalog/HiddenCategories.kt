package com.akashtv.core.catalog

enum class CatalogType { LIVE, MOVIE, SERIES }

/**
 * Provider categories that are dropped completely (SPEC 4.7). Sync skips them, so their items
 * never enter the database, never show anywhere (Search included) and never cost TMDB calls.
 * Items already stored from them are deleted on the next sync.
 *
 * This is the one place that holds the list. Match is by category type plus name, so the movie
 * and series categories called Kolkata, Hindi and English stay. New provider categories are
 * kept unless they are added here.
 */
object HiddenCategories {
    private val live = setOf(
        "kolkata", "hindi", "hindi movies", "english", "infotainment",
        "news", "kids", "islamic", "us communitytv",
    )
    private val movie = setOf("music")
    private val series = emptySet<String>()

    private fun key(name: String) = name.trim().lowercase().replace(Regex("\\s+"), " ")

    fun isDropped(type: CatalogType, categoryName: String?): Boolean {
        if (categoryName == null) return false
        val k = key(categoryName)
        return when (type) {
            CatalogType.LIVE -> k in live
            CatalogType.MOVIE -> k in movie
            CatalogType.SERIES -> k in series
        }
    }
}
