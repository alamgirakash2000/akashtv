package com.akashtv.core.text

import java.text.Normalizer

/** Text helpers shared by cleaning, matching and search. */
object Text {
    private val marks = Regex("\\p{Mn}+")
    private val apostrophes = Regex("['’`´ʼ]")
    private val nonWord = Regex("[^\\p{L}\\p{N}]+")
    private val spaces = Regex("\\s+")

    /** The provider data lost some characters to bad encoding. A spaced one was a dash, a joined one an apostrophe. */
    fun fixBroken(s: String): String =
        if ('�' !in s) s else s.replace(" � ", " - ").replace("�", "'")

    fun hasBengali(s: String): Boolean = s.any { it in 'ঀ'..'৿' }

    /** Strip accents. Bengali must be transliterated first because its vowel signs are marks too. */
    fun foldAccents(s: String): String = marks.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "")

    /**
     * Normal form for comparing titles: Latin letters, lower case, no accents,
     * no punctuation, "&" spelled out, single spaces. Bengali script is transliterated.
     */
    fun norm(s: String): String {
        var t = fixBroken(s)
        if (hasBengali(t)) t = Bangla.toLatin(t)
        t = foldAccents(t).lowercase()
        t = t.replace("&", " and ")
        t = apostrophes.replace(t, "")
        t = nonWord.replace(t, " ")
        return spaces.replace(t, " ").trim()
    }

    fun tokens(s: String): List<String> = norm(s).split(' ').filter { it.isNotEmpty() }

    /** Collapse whitespace and trim, keeping case and punctuation. */
    fun tidy(s: String): String = spaces.replace(fixBroken(s), " ").trim()

    private val stopWords = setOf("the", "a", "an", "of", "and", "in", "on", "to")

    /** Tokens without small filler words. Used for loose title comparison. */
    fun keyTokens(s: String): List<String> = tokens(s).filter { it !in stopWords }.ifEmpty { tokens(s) }

    private val roman = mapOf(
        "i" to "1", "ii" to "2", "iii" to "3", "iv" to "4", "v" to "5",
        "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9", "x" to "10",
    )

    /** Normal form that also turns roman numerals into digits, so "Rocky II" equals "Rocky 2". */
    fun normNumbers(s: String): String =
        tokens(s).joinToString(" ") { roman[it] ?: it }
}
