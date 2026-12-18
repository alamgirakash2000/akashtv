package com.akashtv.core.match

import com.akashtv.core.tmdb.TmdbDetails
import com.akashtv.core.tmdb.TmdbListItem
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min

/**
 * What we know about a provider title when looking for it on TMDB.
 * Build title, altTitle, nameLanguage and dubbed from TitleCleaner.clean(providerName).
 */
data class MatchQuery(
    /** CleanTitle.title. */
    val title: String,
    /** CleanTitle.year, else the provider year or release date year. */
    val year: Int?,
    /** Provider "o_name" after TitleCleaner, or another spelling. */
    val originalTitle: String? = null,
    /** Language the provider category implies: "bn" (Bangla, Kolkata), "hi" (Hindi), "en" (English) or null. */
    val langHint: String? = null,
    /** Provider runtime in minutes, null or 0 when unknown. */
    val runtimeMin: Int? = null,
    /** TMDB poster file name from the provider image URL, like "/abc.jpg". */
    val posterPath: String? = null,
    val isSeries: Boolean = false,
    /** CleanTitle.alt: bracket text or the Bengali script name. */
    val altTitle: String? = null,
    /** CleanTitle.language: the audio language written in the name. */
    val nameLanguage: String? = null,
    /** CleanTitle.dubbed. */
    val dubbed: Boolean = false,
    /** Provider plot. */
    val plot: String? = null,
    /** Provider director names in provider order. Matcher.splitNames turns the provider text into a list. */
    val directors: List<String> = emptyList(),
    /** Provider cast names in provider order. */
    val cast: List<String> = emptyList(),
    /** TMDB id the provider gave in get_vod_info, if any. A candidate with this id gets the provider prior. */
    val providerTmdbId: Long? = null,
)

/**
 * One TMDB title. Some fields only come with a details call (`/movie/{id}` or `/tv/{id}` with
 * append_to_response=alternative_titles,images,credits and include_image_language=Matcher.IMAGE_LANGS):
 * altTitles, runtimeMin, posterPaths and people. Search and credit lists give the rest.
 */
data class Candidate(
    val tmdbId: Long,
    val title: String,
    val originalTitle: String,
    val year: Int?,
    val language: String?,
    val posterPath: String?,
    val voteCount: Int = 0,
    val popularity: Double = 0.0,
    /** Details only. */
    val altTitles: List<String> = emptyList(),
    /** Details only. */
    val runtimeMin: Int? = null,
    /** In search results and in details. */
    val overview: String? = null,
    /** Details with credits only: the first 15 cast names, the directors and the creators. Null when unknown. */
    val people: List<String>? = null,
    /** Details with images only: every poster file name. */
    val posterPaths: List<String> = emptyList(),
    /** True when built from a details call. */
    val detailed: Boolean = false,
) {
    companion object {
        /** From a search result or a person credit. */
        fun of(i: TmdbListItem) = Candidate(
            tmdbId = i.id,
            title = i.displayTitle,
            originalTitle = i.originalTitle ?: i.originalName ?: "",
            year = i.year,
            language = i.originalLanguage?.ifEmpty { null },
            posterPath = i.posterPath?.ifEmpty { null },
            voteCount = i.voteCount,
            popularity = i.popularity,
            overview = i.overview,
        )

        /** From a details call. */
        fun of(d: TmdbDetails): Candidate {
            val isMovie = d.title != null || d.originalTitle != null
            val people = d.credits?.let { c ->
                (c.cast.take(15).map { it.name } + c.crew.filter { it.job == "Director" }.map { it.name } +
                    d.createdBy.map { it.name }).filter { it.isNotEmpty() }
            }
            return Candidate(
                tmdbId = d.id,
                title = d.displayTitle,
                originalTitle = d.originalTitle ?: d.originalName ?: "",
                year = d.year,
                language = d.originalLanguage?.ifEmpty { null },
                posterPath = d.posterPath?.ifEmpty { null },
                voteCount = d.voteCount,
                popularity = d.popularity,
                altTitles = d.alternativeTitles?.all.orEmpty().map { it.title }.filter { it.isNotEmpty() },
                runtimeMin = (if (isMovie) d.runtime else d.episodeRunTime.firstOrNull())?.takeIf { it > 0 },
                overview = d.overview,
                people = people,
                posterPaths = d.images?.posters.orEmpty().map { it.filePath }.filter { it.isNotEmpty() },
                detailed = true,
            )
        }
    }
}

/** Every term of a score. The total is the plain sum of all of them except sim. */
data class ScoreParts(
    val title: Double = 0.0,
    /** Title similarity 0..1, rounded to 3 places. */
    val sim: Double = 0.0,
    val year: Double = 0.0,
    val lang: Double = 0.0,
    val runtime: Double = 0.0,
    val poster: Double = 0.0,
    val plot: Double = 0.0,
    val providerId: Double = 0.0,
    val people: Double = 0.0,
    val popularity: Double = 0.0,
    val unique: Double = 0.0,
) {
    val total: Double get() = title + year + lang + runtime + poster + plot + providerId + people + popularity + unique
}

data class Scored(
    val candidate: Candidate,
    /** Raw sum of the terms. It can go above 1 or below 0. */
    val score: Double,
    val titleScore: Double,
    val posterMatch: Boolean,
    val parts: ScoreParts = ScoreParts(),
    /** Passes the accept rule on its own. */
    val acceptable: Boolean = false,
) {
    /** The score clamped to 0..1, to store and show. */
    val confidence: Double get() = score.coerceIn(0.0, 1.0)
}

/**
 * best is the best acceptable candidate when there is one, else the top score.
 * top holds the first 5 in that order, ranked holds all of them.
 */
data class MatchResult(val best: Scored?, val accepted: Boolean, val top: List<Scored>, val ranked: List<Scored> = top)

/**
 * Scores TMDB candidates for one provider title. The same plain sums as tools/catalog/matcher.py,
 * see the Matching section of tools/catalog/REPORT.md for the steps around it.
 *
 * Steps for the caller:
 * 1. Provider tmdb_id: fetch its details and accept it when validatesProviderId says so.
 * 2. Run searchQueries in order (search results only) and pick after each one. Stop when isStrong.
 * 3. When needsRefine, fetch details for refineTargets and pick again.
 * 4. Still not accepted: for each name in creditLookupNames, find the person, read their credits,
 *    keep the ones keepCredit allows, pick again, stop when accepted.
 * 5. Still not accepted: search firstWordQuery with the year, then step 3 again.
 */
object Matcher {
    const val W_TITLE = 0.60
    const val YEAR_EXACT = 0.20
    const val YEAR_STEP = 0.08
    const val YEAR_FLOOR = -0.30
    const val YEAR_UNKNOWN = -0.05
    val LANG_BONUS = mapOf("bn" to 0.10, "hi" to 0.08, "en" to 0.05)
    val LANG_PENALTY = mapOf("bn" to 0.15, "hi" to 0.08, "en" to 0.05)
    const val RUNTIME_CLOSE = 0.05
    const val RUNTIME_FAR = -0.10
    const val POSTER_BONUS = 0.40
    const val PLOT_STRONG = 0.20
    const val PLOT_WEAK = 0.10
    const val PROVIDER_ID_PRIOR = 0.15
    const val PEOPLE_MATCH = 0.15
    const val PEOPLE_MISMATCH = -0.15
    const val PEOPLE_NAME_SIM = 0.85
    const val POPULARITY_MAX = 0.03
    const val SUBTITLE_FACTOR = 0.90
    const val ACCEPT = 0.70
    const val WEAK_TITLE = 0.80
    const val STRONG = 0.90
    const val REFINE_FLOOR = 0.45
    const val REFINE_MARGIN = 0.10
    const val PEOPLE_MIN_SIM = 0.60
    const val UNIQUE_BONUS = 0.05
    const val UNIQUE_SIM = 0.95
    const val UNIQUE_OTHERS = 0.90
    const val FIRST_WORD_MIN = 4

    /** Poster languages to ask for with details. */
    const val IMAGE_LANGS = "en,bn,hi,ta,te,ml,kn,ko,null"

    val acceptThreshold: Double get() = ACCEPT

    // ------------------------------------------------------------------
    // Text helpers
    // ------------------------------------------------------------------

    private val nonAlnum = Regex("[^0-9a-z\\u0980-\\u09ff\\u0900-\\u097f\\u0b80-\\u0bff\\u0c00-\\u0c7f\\u0d00-\\u0d7f\\uac00-\\ud7af\\u3040-\\u30ff\\u4e00-\\u9fff]+")
    private val apostrophes = Regex("['\\u2019`]")
    private val subtitleSplit = com.akashtv.core.text.unicodeRegex("\\s*(?::|\\s-\\s|\\s\\u2013\\s|\\s\\u2014\\s)\\s*")
    private val word = Regex("[a-z0-9]+")

    // Characters with a non zero canonical combining class (Unicode 14, the BMP). NFKD and then
    // dropping these is what Python's unicodedata.combining check does. Indic vowel signs have
    // class 0 and stay.
    private val combining: BooleanArray = BooleanArray(0x10000).also { table ->
        val ranges = "0300-034e 0350-036f 0483-0487 0591-05bd 05bf 05c1-05c2 05c4-05c5 05c7 0610-061a 064b-065f " +
            "0670 06d6-06dc 06df-06e4 06e7-06e8 06ea-06ed 0711 0730-074a 07eb-07f3 07fd 0816-0819 " +
            "081b-0823 0825-0827 0829-082d 0859-085b 0898-089f 08ca-08e1 08e3-08ff 093c 094d 0951-0954 " +
            "09bc 09cd 09fe 0a3c 0a4d 0abc 0acd 0b3c 0b4d 0bcd " +
            "0c3c 0c4d 0c55-0c56 0cbc 0ccd 0d3b-0d3c 0d4d 0dca 0e38-0e3a 0e48-0e4b " +
            "0eb8-0eba 0ec8-0ecb 0f18-0f19 0f35 0f37 0f39 0f71-0f72 0f74 0f7a-0f7d 0f80 " +
            "0f82-0f84 0f86-0f87 0fc6 1037 1039-103a 108d 135d-135f 1714-1715 1734 17d2 " +
            "17dd 18a9 1939-193b 1a17-1a18 1a60 1a75-1a7c 1a7f 1ab0-1abd 1abf-1ace 1b34 " +
            "1b44 1b6b-1b73 1baa-1bab 1be6 1bf2-1bf3 1c37 1cd0-1cd2 1cd4-1ce0 1ce2-1ce8 1ced " +
            "1cf4 1cf8-1cf9 1dc0-1dff 20d0-20dc 20e1 20e5-20f0 2cef-2cf1 2d7f 2de0-2dff 302a-302f " +
            "3099-309a a66f a674-a67d a69e-a69f a6f0-a6f1 a806 a82c a8c4 a8e0-a8f1 a92b-a92d " +
            "a953 a9b3 a9c0 aab0 aab2-aab4 aab7-aab8 aabe-aabf aac1 aaf6 abed " +
            "fb1e fe20-fe2f"
        for (r in ranges.split(' ')) {
            val (a, b) = if ('-' in r) r.split('-').map { it.toInt(16) } else listOf(r.toInt(16), r.toInt(16))
            for (c in a..b) table[c] = true
        }
    }

    /** Lowercase, no accents, no punctuation, "&" as "and". Latin, Indic, Hangul, kana and CJK letters stay. */
    fun norm(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        val d = Normalizer.normalize(s, Normalizer.Form.NFKD)
        val sb = StringBuilder(d.length)
        for (ch in d) if (!combining[ch.code]) sb.append(ch)
        var t = sb.toString().lowercase().replace("&", " and ")
        t = apostrophes.replace(t, "")
        t = nonAlnum.replace(t, " ")
        return t.split(' ').filter { it.isNotEmpty() }.joinToString(" ")
    }

    private fun words(s: String) = s.split(' ').filter { it.isNotEmpty() }

    private fun sortedWords(s: String) = words(s).sorted().joinToString(" ")

    /** 1 - indel distance / total length, the normalized Indel similarity of rapidfuzz. */
    fun ratio(a: String, b: String): Double {
        val total = a.length + b.length
        if (total == 0) return 1.0
        val dist = total - 2 * lcs(a, b)
        return 1.0 - dist.toDouble() / total
    }

    private fun lcs(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty()) return 0
        var prev = IntArray(b.length + 1)
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                cur[j] = if (a[i - 1] == b[j - 1]) prev[j - 1] + 1 else max(prev[j], cur[j - 1])
            }
            val t = prev
            prev = cur
            cur = t
            cur.fill(0)
        }
        return prev[b.length]
    }

    /** Similarity of two titles in 0..1. A main title before ":" or " - " counts SUBTITLE_FACTOR. */
    fun titleSim(aRaw: String, bRaw: String): Double {
        val a = norm(aRaw)
        val b = norm(bRaw)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        var best = max(ratio(a, b), ratio(sortedWords(a), sortedWords(b)))
        val aMain = norm(subtitleSplit.split(aRaw.trim(), 2)[0])
        val bMain = norm(subtitleSplit.split(bRaw.trim(), 2)[0])
        if ((aMain != a || bMain != b) && aMain.isNotEmpty() && bMain.isNotEmpty()) {
            val sub = listOf(aMain to b, a to bMain, aMain to bMain)
                .filter { (x, y) -> words(x).size >= 2 || words(y).size >= 2 || x == y }
                .maxOfOrNull { (x, y) -> ratio(x, y) }
            if (sub != null) best = max(best, SUBTITLE_FACTOR * sub)
        }
        return best
    }

    /** Similarity of two person names in 0..1, word order ignored. */
    fun nameSim(aRaw: String, bRaw: String): Double {
        val a = norm(aRaw)
        val b = norm(bRaw)
        if (a.isEmpty() || b.isEmpty()) return 0.0
        return max(ratio(a, b), ratio(sortedWords(a), sortedWords(b)))
    }

    /** Share of the smaller word set (words of 4+ letters) found in the other. Both need 5+ words. */
    fun plotOverlap(a: String, b: String): Double {
        val wa = word.findAll(norm(a)).map { it.value }.filter { it.length >= 4 }.toSet()
        val wb = word.findAll(norm(b)).map { it.value }.filter { it.length >= 4 }.toSet()
        if (wa.size < 5 || wb.size < 5) return 0.0
        return wa.count { it in wb }.toDouble() / min(wa.size, wb.size)
    }

    /** Python round(x, 3): the exact binary value rounded half to even. */
    private fun r3(x: Double): Double = BigDecimal(x).setScale(3, RoundingMode.HALF_EVEN).toDouble()

    /** "A, B ,C" to ["A", "B", "C"]. */
    fun splitNames(s: String?): List<String> = s.orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }

    // ------------------------------------------------------------------
    // Query helpers
    // ------------------------------------------------------------------

    /** Titles to compare and search with: the clean title, then alt, then the original name, then the symbol form. */
    fun names(q: MatchQuery): List<String> {
        val out = arrayListOf(q.title)
        val seen = hashSetOf(norm(q.title))
        for (n in listOf(q.altTitle, q.originalTitle, symbolForm(q.title))) {
            if (n.isNullOrEmpty()) continue
            if (norm(n).isNotEmpty() && seen.add(norm(n))) out += n
        }
        return out
    }

    private val equalsWord = Regex("(?i)\\s*\\bequals?(?:\\s+to)?\\b\\s*")
    private val plusWord = Regex("(?i)\\s+\\bplus\\b\\s+")

    /**
     * Providers spell out symbols that the real title uses: "X Equals To Prem" is "X=Prem".
     * Null when the title has no such word.
     */
    fun symbolForm(title: String): String? {
        val s = plusWord.replace(equalsWord.replace(title, "="), "+").trim()
        return s.takeIf { it != title.trim() && it.isNotEmpty() }
    }

    private val trailingIa = Regex("(?<=[^aeiouy])ia\\b")
    private val trailingIya = Regex("iya\\b")

    /**
     * Other common spellings of one romanized Bangla title: o written as a ("Poran" and "Paran"),
     * "aw" for o ("Mishawr" and "Mishor"), "ia" and "iya", and the words written together.
     */
    fun banglaSpellings(title: String): List<String> {
        val t = title.trim()
        val out = LinkedHashSet<String>()
        out += t.replace('o', 'a').replace('O', 'A')
        out += t.replace("aw", "o").replace("Aw", "O")
        out += if (trailingIya.containsMatchIn(t)) trailingIya.replace(t, "ia") else trailingIa.replace(t, "iya")
        out += t.replace(" ", "")
        out += t.replace(" ", "").replace('o', 'a').replace('O', 'A')
        return out.filter { it != t && it.isNotEmpty() }
    }

    /**
     * Extra searches for a Bangla title that the normal steps could not match, in order:
     * each spelling of banglaSpellings with the year and without, the first two words of a
     * longer title (also with o written as a) with the year. The caller also searches the title
     * in TMDB's Bengali language.
     */
    fun banglaRetryQueries(q: MatchQuery): List<Pair<String, Int?>> {
        val done = searchQueries(q).map { it.first.lowercase() to it.second }.toHashSet()
        val out = ArrayList<Pair<String, Int?>>()
        fun add(s: String, y: Int?) {
            if (s.isNotBlank() && done.add(s.lowercase() to y)) out += s to y
        }
        val bases = listOf(q.title) + listOfNotNull(q.originalTitle).filter { norm(it) != norm(q.title) }
        for (base in bases) {
            for (s in banglaSpellings(base)) {
                if (q.year != null) add(s, q.year)
                add(s, null)
            }
            val w = base.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (w.size >= 3) {
                val two = w.take(2).joinToString(" ")
                if (two.length >= FIRST_WORD_MIN + 2) {
                    add(two, q.year)
                    add(two.replace('o', 'a').replace('O', 'A'), q.year)
                }
            }
        }
        return out
    }

    private fun pickNames(q: MatchQuery, nDir: Int, nCast: Int): List<String> {
        val out = ArrayList<String>()
        for (x in q.directors.take(nDir) + q.cast.take(nCast)) if (x !in out) out += x
        return out
    }

    /** Names compared with the candidate credits: up to 2 directors and 4 cast. */
    fun creditNames(q: MatchQuery): List<String> = pickNames(q, 2, 4)

    /** People whose TMDB credits the fallback looks through: the first director and the first two cast. */
    fun creditLookupNames(q: MatchQuery): List<String> = pickNames(q, 1, 2)

    /** Category language, unless the name has an audio tag or says dubbed. */
    fun expectedLang(q: MatchQuery): String? =
        if (q.nameLanguage != null || q.dubbed) null else q.langHint?.takeIf { it in LANG_BONUS }

    /** Searches in order: title with year, title, then each other name with year and without. */
    fun searchQueries(q: MatchQuery): List<Pair<String, Int?>> {
        val all = ArrayList<Pair<String, Int?>>()
        val ns = names(q)
        for (n in ns) {
            if (q.year != null) all += n to q.year
            all += n to null
        }
        val seen = HashSet<Pair<String, Int?>>()
        return all.filter { (n, y) -> n.isNotEmpty() && seen.add(n.lowercase() to y) }
    }

    /** Last search: the first word of a title of 2+ words when it has FIRST_WORD_MIN+ letters, else null. */
    fun firstWordQuery(title: String): String? {
        val w = title.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        return if (w.size >= 2 && w[0].length >= FIRST_WORD_MIN) w[0] else null
    }

    /** A title from a person's credits is worth scoring when it has the provider poster or a close title. */
    fun keepCredit(q: MatchQuery, c: Candidate): Boolean {
        if (q.posterPath != null && q.posterPath.isNotEmpty() && c.posterPath == q.posterPath) return true
        var best = 0.0
        for (p in names(q)) for (t in listOf(c.title, c.originalTitle)) {
            if (p.isNotEmpty() && t.isNotEmpty()) best = max(best, titleSim(p, t))
        }
        return best >= PEOPLE_MIN_SIM
    }

    // ------------------------------------------------------------------
    // Scoring
    // ------------------------------------------------------------------

    fun acceptable(score: Double, parts: ScoreParts): Boolean {
        if (score < ACCEPT) return false
        if (parts.sim < WEAK_TITLE && parts.poster == 0.0 && parts.plot == 0.0 && parts.providerId == 0.0) return false
        return true
    }

    fun score(q: MatchQuery, c: Candidate): Scored {
        val qNames = names(q)
        val cNames = listOf(c.title, c.originalTitle) + c.altTitles
        var best = 0.0
        for (p in qNames) for (t in cNames) {
            if (p.isNotEmpty() && t.isNotEmpty()) best = max(best, titleSim(p, t))
        }
        val title = r3(W_TITLE * best)
        val sim = r3(best)

        val year = if (q.year != null && c.year != null) {
            r3(max(YEAR_FLOOR, YEAR_EXACT - YEAR_STEP * abs(q.year - c.year)))
        } else {
            YEAR_UNKNOWN
        }

        val exp = expectedLang(q)
        val lang = if (exp != null && !c.language.isNullOrEmpty()) {
            if (c.language == exp) LANG_BONUS.getValue(exp) else -LANG_PENALTY.getValue(exp)
        } else {
            0.0
        }

        val qr = q.runtimeMin ?: 0
        val cr = c.runtimeMin ?: 0
        val runtime = if (qr != 0 && cr != 0) {
            val d = abs(qr - cr)
            if (d <= 10) RUNTIME_CLOSE else if (d > 30) RUNTIME_FAR else 0.0
        } else {
            0.0
        }

        val qp = q.posterPath.orEmpty()
        val poster = if (qp.isNotEmpty() && (c.posterPath == qp || qp in c.posterPaths)) POSTER_BONUS else 0.0

        val ov = if (!q.plot.isNullOrEmpty() && !c.overview.isNullOrEmpty()) plotOverlap(q.plot, c.overview) else 0.0
        val plot = if (ov >= 0.5) PLOT_STRONG else if (ov >= 0.3) PLOT_WEAK else 0.0

        val providerId = if (q.providerTmdbId != null && q.providerTmdbId != 0L && c.tmdbId == q.providerTmdbId) PROVIDER_ID_PRIOR else 0.0

        val credits = creditNames(q)
        val cp = c.people.orEmpty()
        val people = if (credits.isNotEmpty() && cp.isNotEmpty()) {
            if (credits.any { a -> cp.any { b -> nameSim(a, b) >= PEOPLE_NAME_SIM } }) {
                PEOPLE_MATCH
            } else if (credits.size >= 2 && cp.size >= 2) {
                PEOPLE_MISMATCH
            } else {
                0.0
            }
        } else {
            0.0
        }

        val popularity = r3(POPULARITY_MAX * min(1.0, log10(1.0 + c.voteCount) / 3))

        val parts = ScoreParts(title, sim, year, lang, runtime, poster, plot, providerId, people, popularity)
        val total = parts.total
        return Scored(c, total, sim, poster > 0, parts, acceptable(total, parts))
    }

    /**
     * Scores every candidate, adds the unique bonus (the only candidate with sim >= 0.95 when no
     * other reaches 0.90), ranks by score and moves the best acceptable one to the front.
     * Each TMDB id counts once: a detailed copy wins over a search copy.
     */
    fun pick(q: MatchQuery, candidates: List<Candidate>): MatchResult {
        val byId = LinkedHashMap<Long, Scored>()
        for (c in candidates) {
            val s = score(q, c)
            val old = byId[c.tmdbId]
            if (old == null || (c.detailed && !old.candidate.detailed) || (c.detailed == old.candidate.detailed && s.score > old.score)) {
                byId[c.tmdbId] = s
            }
        }
        var scored = byId.values.toList()
        val close = scored.filter { it.parts.sim >= UNIQUE_OTHERS }
        if (close.size == 1 && close[0].parts.sim >= UNIQUE_SIM) {
            val u = close[0]
            val parts = u.parts.copy(unique = UNIQUE_BONUS)
            val total = u.score + UNIQUE_BONUS
            val boosted = u.copy(score = total, parts = parts, acceptable = acceptable(total, parts))
            scored = scored.map { if (it === u) boosted else it }
        }
        val ranked = scored.sortedByDescending { it.score }.toMutableList()
        val firstOk = ranked.firstOrNull { it.acceptable }
        if (firstOk != null && firstOk !== ranked[0]) {
            ranked.remove(firstOk)
            ranked.add(0, firstOk)
        }
        val best = ranked.firstOrNull()
        return MatchResult(best, best?.acceptable == true, ranked.take(5), ranked)
    }

    /** The provider's own TMDB id is trusted when its details pass the same accept rule, with the provider prior. */
    fun validatesProviderId(q: MatchQuery, c: Candidate): Boolean =
        score(q.copy(providerTmdbId = c.tmdbId), c).acceptable

    /** Searching can stop: the best score reached STRONG. */
    fun isStrong(result: MatchResult): Boolean = (result.ranked.maxOfOrNull { it.score } ?: 0.0) >= STRONG

    /** Details are worth fetching: the best is below STRONG or the top two are within REFINE_MARGIN. */
    fun needsRefine(result: MatchResult): Boolean {
        val top = result.ranked.sortedByDescending { it.score }
        if (top.isEmpty()) return false
        val closeTie = top.size > 1 && top[0].score - top[1].score < REFINE_MARGIN
        return top[0].score < STRONG || closeTie
    }

    /** Candidates to fetch details for: the top 3 at REFINE_FLOOR or more that have no details yet. */
    fun refineTargets(result: MatchResult): List<Candidate> {
        if (!needsRefine(result)) return emptyList()
        return result.ranked.sortedByDescending { it.score }.take(3)
            .filter { it.score >= REFINE_FLOOR && !it.candidate.detailed }
            .map { it.candidate }
    }
}
