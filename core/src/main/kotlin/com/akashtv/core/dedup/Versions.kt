package com.akashtv.core.dedup

import com.akashtv.core.text.CleanTitle
import com.akashtv.core.text.Text

/** Groups provider entries of the same title and names each copy for the Version picker. */
object Versions {
    /**
     * Key used before TMDB matching: normalized title, numbers as digits, year, and the
     * language the category implies. The same "Title (Year)" can be two films in two
     * categories, so copies only join here when the category language agrees too.
     * Real duplicates across categories are joined later by TMDB id.
     */
    fun groupKey(clean: CleanTitle, isSeries: Boolean, categoryLang: String?): String {
        val base = Text.normNumbers(clean.title)
        return (if (isSeries) "s|" else "m|") + base + "|" + (clean.year ?: "") + "|" + (categoryLang ?: "")
    }

    private val langNames = mapOf(
        "bn" to "Bangla", "hi" to "Hindi", "en" to "English", "ta" to "Tamil", "te" to "Telugu",
        "ml" to "Malayalam", "kn" to "Kannada", "ko" to "Korean", "ja" to "Japanese", "ur" to "Urdu",
        "es" to "Spanish", "fr" to "French", "tr" to "Turkish", "zh" to "Chinese", "ar" to "Arabic",
    )

    fun languageName(code: String?): String? = code?.let { c ->
        when {
            c == "mul" -> "Multi audio"
            '+' in c -> c.split('+').joinToString(" + ") { langNames[it] ?: it.uppercase() }
            else -> langNames[c] ?: c.uppercase()
        }
    }

    /**
     * Label for one copy, for example "4K", "FHD", "Bangla dubbed", "Hindi dubbed 4K".
     * Quality comes from the name tags, or from the container when the name has none.
     */
    fun label(clean: CleanTitle, container: String?): String {
        val parts = ArrayList<String>()
        if (clean.dubbed) {
            parts += (languageName(clean.language)?.let { "$it dubbed" } ?: "Dubbed")
        } else if (clean.language != null) {
            languageName(clean.language)?.let { parts += it }
        }
        clean.quality?.let { parts += it }
        if (parts.isEmpty()) parts += "Original"
        return parts.joinToString(" ") + (container?.let { if (it.equals("mkv", true) || it.equals("mp4", true)) "" else " (${it.uppercase()})" } ?: "")
    }

    private val qualityRank = mapOf("4K" to 4, "UHD" to 4, "FHD" to 3, "1080P" to 3, "HD" to 2, "720P" to 2, "SD" to 1, "480P" to 1)

    /** Default pick when nothing is remembered: original audio first, then best quality. */
    fun defaultOrder(labels: List<Pair<Long, CleanTitle>>): List<Long> =
        labels.sortedWith(
            compareBy<Pair<Long, CleanTitle>> { if (it.second.dubbed) 1 else 0 }
                .thenByDescending { qualityRank[it.second.quality?.uppercase()] ?: 2 },
        ).map { it.first }
}
