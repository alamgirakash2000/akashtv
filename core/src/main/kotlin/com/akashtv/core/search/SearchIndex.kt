package com.akashtv.core.search

import com.akashtv.core.text.Bangla
import com.akashtv.core.text.Text
import kotlin.math.max
import kotlin.math.min

enum class FieldKind(val weight: Double) {
    TITLE(1.0), ORIGINAL(0.97), ALT(0.9), PERSON(0.86), GENRE(0.7), LANGUAGE(0.7), KEYWORD(0.6), CATEGORY(0.5)
}

class SearchField(val kind: FieldKind, val text: String)

class SearchDoc(
    val id: Long,
    /** 0 movie, 1 series, 2 live channel. */
    val type: Int,
    val title: String,
    val fields: List<SearchField>,
    /** 0..1, how well known the title is. */
    val popularity: Double = 0.0,
    val genres: Set<String> = emptySet(),
    val language: String? = null,
)

data class SearchHit(
    val id: Long,
    val type: Int,
    val title: String,
    val score: Double,
    val textScore: Double,
    /** The field that matched best, for showing why a result is here. */
    val matchedKind: FieldKind,
    val matchedText: String,
)

data class SearchResult(
    val hits: List<SearchHit>,
    val suggestions: List<String>,
    val didYouMean: String?,
    val tookMs: Long,
)

/**
 * In-memory search over the library. Trigrams find candidates fast, then each candidate is
 * scored token by token with exact, prefix, edit distance and Bangla sound-key matching.
 */
class SearchIndex(input: List<SearchDoc>) {
    private class Tok(val text: String, val sound: String)
    private class IField(val kind: FieldKind, val raw: String, val tokens: Array<Tok>)
    private class IDoc(val doc: SearchDoc, val fields: Array<IField>)

    private val docs: Array<IDoc>
    private val trigrams = HashMap<String, IntArray>()
    private val vocabulary = HashMap<String, Int>()

    val size: Int get() = docs.size

    private val hyphenated = Regex("[^\\s\\-‐]+(?:[\\-‐][^\\s\\-‐]+)+")
    private val dashes = Regex("[\\-‐]")

    init {
        val postings = HashMap<String, MutableSet<Int>>()
        // Genres, keywords and names repeat across thousands of titles, so each distinct text
        // and word is worked out once. This keeps the build fast on the stick.
        val tokCache = HashMap<String, Tok>()
        val gramCache = HashMap<String, List<String>>()
        val fieldCache = HashMap<String, Array<Tok>>()
        fun toks(text: String): Array<Tok> = fieldCache.getOrPut(text) {
            (Text.tokens(text) + hyphenJoined(text)).distinct()
                .map { w -> tokCache.getOrPut(w) { Tok(w, Bangla.soundKeyWord(w)) } }
                .toTypedArray()
        }
        fun gramsOf(t: String) = gramCache.getOrPut(t) { grams(t) }
        docs = Array(input.size) { i ->
            val d = input[i]
            val fields = d.fields.filter { it.text.isNotBlank() }.map { f ->
                val toks = toks(f.text)
                for (t in toks) {
                    for (g in gramsOf(t.text)) postings.getOrPut(g) { HashSet() }.add(i)
                    for (g in gramsOf("~" + t.sound)) postings.getOrPut(g) { HashSet() }.add(i)
                    if (f.kind == FieldKind.TITLE || f.kind == FieldKind.ORIGINAL || f.kind == FieldKind.PERSON || f.kind == FieldKind.GENRE) {
                        vocabulary.merge(t.text, 1, Int::plus)
                    }
                }
                IField(f.kind, f.text, toks)
            }.toTypedArray()
            IDoc(d, fields)
        }
        postings.forEach { (k, v) -> trigrams[k] = v.toIntArray() }
    }

    /** "Spider-Man" is also stored as "spiderman", so a query typed without the hyphen still finds it. */
    private fun hyphenJoined(text: String): List<String> {
        if ('-' !in text && '‐' !in text) return emptyList()
        return hyphenated.findAll(text).map { Text.norm(it.value.replace(dashes, "")) }
            .filter { it.isNotEmpty() && ' ' !in it }.toList()
    }

    private fun grams(t: String): List<String> {
        if (t.startsWith("~")) return grams(t.substring(1)).map { "~$it" }
        if (t.isEmpty()) return emptyList()
        val p = " $t "
        if (p.length < 3) return listOf(p)
        return (0..p.length - 3).map { p.substring(it, it + 3) }
    }

    /**
     * @param taste optional score in 0..1 per document from the profile's taste.
     */
    fun search(query: String, limit: Int = 40, taste: ((SearchDoc) -> Double)? = null): SearchResult {
        val t0 = System.nanoTime()
        val qTokens = Text.tokens(query)
        if (qTokens.isEmpty()) return SearchResult(emptyList(), emptyList(), null, 0)
        val qSounds = qTokens.map { Bangla.soundKeyWord(it) }

        // Candidates: documents sharing trigrams with any query token.
        val counts = HashMap<Int, Int>()
        for ((i, qt) in qTokens.withIndex()) {
            for (g in grams(qt)) trigrams[g]?.forEach { counts.merge(it, 1, Int::plus) }
            if (qSounds[i].length >= 2) for (g in grams(qSounds[i])) trigrams["~$g"]?.forEach { counts.merge(it, 1, Int::plus) }
        }
        val candidates = counts.entries.sortedByDescending { it.value }.take(600).map { it.key }

        val hits = ArrayList<SearchHit>()
        for (ci in candidates) {
            val d = docs[ci]
            var crossSum = 0.0
            var bestKind = FieldKind.TITLE
            var bestText = d.doc.title
            var bestField = 0.0
            val perToken = DoubleArray(qTokens.size)
            for (f in d.fields) {
                var fieldSum = 0.0
                for ((qi, qt) in qTokens.withIndex()) {
                    var best = 0.0
                    for (t in f.tokens) {
                        val s = tokenSim(qt, qSounds[qi], t, last = qi == qTokens.lastIndex)
                        if (s > best) best = s
                        if (best >= 1.0) break
                    }
                    fieldSum += best
                    val w = best * f.kind.weight
                    if (w > perToken[qi]) perToken[qi] = w
                }
                // Whole field coverage: penalize long fields a little so exact titles win.
                val coverage = qTokens.size.toDouble() / max(qTokens.size, f.tokens.size)
                val fieldScore = (fieldSum / qTokens.size) * f.kind.weight * (0.85 + 0.15 * coverage)
                if (fieldScore > bestField) {
                    bestField = fieldScore; bestKind = f.kind; bestText = f.raw
                }
            }
            if (perToken.any { it < 0.45 }) continue
            crossSum = perToken.average()
            // Every word matched somewhere, for example "bangla comedy" over the language and genre
            // fields. That counts even when no single field holds the whole query.
            val text = max(0.55 * bestField + 0.45 * crossSum, 0.85 * crossSum)
            if (text < 0.55) continue
            val tasteScore = taste?.invoke(d.doc) ?: 0.0
            val score = text * 0.78 + d.doc.popularity * 0.14 + tasteScore * 0.08
            hits += SearchHit(d.doc.id, d.doc.type, d.doc.title, score, text, bestKind, bestText)
        }
        hits.sortByDescending { it.score }
        val top = hits.take(limit)

        val suggestions = LinkedHashSet<String>()
        for (h in top) {
            val s = when (h.matchedKind) {
                FieldKind.PERSON, FieldKind.GENRE, FieldKind.LANGUAGE, FieldKind.KEYWORD -> h.matchedText
                else -> h.title
            }
            suggestions += s
            if (suggestions.size >= 6) break
        }

        val didYouMean = if (top.isEmpty() || top.first().textScore < 0.9) correction(qTokens) else null
        return SearchResult(top, suggestions.toList(), didYouMean, (System.nanoTime() - t0) / 1_000_000)
    }

    private fun tokenSim(q: String, qSound: String, t: Tok, last: Boolean): Double {
        if (q == t.text) return 1.0
        // The last token may still be typing.
        if (last && q.length >= 2 && t.text.startsWith(q)) return 0.92 - 0.02 * min(4, t.text.length - q.length) / 4.0
        if (q.length >= 4 && t.text.startsWith(q)) return 0.88
        if (q.length >= 3 && qSound.length >= 2 && qSound == t.sound) return 0.9
        if (q.length < 4) return 0.0
        val maxEdits = when {
            q.length <= 4 -> 1
            q.length <= 8 -> 2
            else -> 3
        }
        val d = osa(q, t.text, maxEdits)
        if (d <= maxEdits) return 1.0 - d.toDouble() / max(q.length, t.text.length) * 1.2
        if (qSound.length >= 4) {
            val ds = osa(qSound, t.sound, 1)
            if (ds <= 1) return 0.82
        }
        return 0.0
    }

    /** Spelling suggestion built from the closest words in the library. */
    private fun correction(qTokens: List<String>): String? {
        var changed = false
        val fixed = qTokens.map { q ->
            if (vocabulary.containsKey(q) || q.length < 4) return@map q
            var best = q
            var bestD = Int.MAX_VALUE
            var bestFreq = 0
            val maxEdits = when {
                q.length <= 4 -> 1
                q.length <= 8 -> 2
                else -> 3
            }
            // Checking the whole vocabulary is cheap at this library size.
            for ((w, freq) in vocabulary) {
                if (kotlin.math.abs(w.length - q.length) > maxEdits) continue
                val d = osa(q, w, maxEdits)
                if (d <= maxEdits && (d < bestD || d == bestD && freq > bestFreq)) {
                    best = w; bestD = d; bestFreq = freq
                }
            }
            if (best != q) changed = true
            best
        }
        return if (changed) fixed.joinToString(" ") else null
    }

    companion object {
        /** Optimal string alignment distance with an early stop once it passes [limit]. */
        fun osa(a: String, b: String, limit: Int): Int {
            if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
            val n = a.length
            val m = b.length
            var prev2 = IntArray(m + 1)
            var prev = IntArray(m + 1) { it }
            var cur = IntArray(m + 1)
            for (i in 1..n) {
                cur[0] = i
                var rowMin = cur[0]
                for (j in 1..m) {
                    val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                    var v = min(min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + cost)
                    if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = min(v, prev2[j - 2] + 1)
                    cur[j] = v
                    if (v < rowMin) rowMin = v
                }
                if (rowMin > limit) return limit + 1
                val t = prev2; prev2 = prev; prev = cur; cur = t
            }
            return prev[m]
        }
    }
}
