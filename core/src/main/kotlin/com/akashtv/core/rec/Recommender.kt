package com.akashtv.core.rec

import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/** What the recommender knows about one library title. */
data class TitleFeatures(
    val id: Long,
    val isSeries: Boolean,
    val genres: Set<String> = emptySet(),
    val keywords: Set<String> = emptySet(),
    val cast: List<String> = emptyList(),
    val director: String? = null,
    val language: String? = null,
    val year: Int? = null,
    val runtimeMin: Int? = null,
    val imdbRating: Double? = null,
    val imdbVotes: Int? = null,
    val tmdbRating: Double = 0.0,
    val tmdbVotes: Int = 0,
    val popularity: Double = 0.0,
    val addedAtMs: Long = 0,
    /** Library title ids that TMDB lists as recommendations or similar to this title. */
    val links: List<Long> = emptyList(),
)

enum class Signal(val weight: Double) {
    FINISHED(1.0), LIKED(1.3), STARTED(0.35), ABANDONED(-0.45), DISLIKED(-1.6)
}

data class Interaction(val titleId: Long, val signal: Signal, val atMs: Long)

class Taste(val weights: Map<String, Double>) {
    val norm: Double = sqrt(weights.values.sumOf { it * it }).coerceAtLeast(1e-9)
    val isEmpty: Boolean get() = weights.isEmpty()
}

object Recommender {
    private fun features(t: TitleFeatures): Map<String, Double> {
        val m = HashMap<String, Double>()
        t.genres.forEach { m["g:" + it.lowercase()] = 1.0 }
        t.keywords.take(25).forEach { m["k:" + it.lowercase()] = 0.5 }
        t.cast.take(5).forEachIndexed { i, c -> m["c:" + c.lowercase()] = 0.8 - i * 0.1 }
        t.director?.let { m["d:" + it.lowercase()] = 0.8 }
        t.language?.let { m["l:$it"] = 1.0 }
        t.year?.let { m["y:" + (it / 10 * 10)] = 0.4 }
        t.runtimeMin?.let { m["r:" + band(it, t.isSeries)] = 0.3 }
        m[if (t.isSeries) "t:series" else "t:movie"] = 0.3
        return m
    }

    private fun band(min: Int, series: Boolean) = when {
        series -> if (min < 30) "short" else "long"
        min < 95 -> "short"
        min < 140 -> "mid"
        else -> "long"
    }

    /** Taste from finished titles and likes (strong), abandoned starts and dislikes (negative). Recent counts more. */
    fun taste(history: List<Interaction>, library: Map<Long, TitleFeatures>, nowMs: Long): Taste {
        val w = HashMap<String, Double>()
        for (h in history) {
            val t = library[h.titleId] ?: continue
            val ageDays = (nowMs - h.atMs) / 86_400_000.0
            val recency = 0.5 + 0.5 * exp(-ageDays / 120.0)
            val s = h.signal.weight * recency
            features(t).forEach { (k, v) -> w.merge(k, v * s, Double::plus) }
        }
        return Taste(w.filterValues { kotlin.math.abs(it) > 1e-6 })
    }

    fun similarity(taste: Taste, t: TitleFeatures): Double {
        if (taste.isEmpty) return 0.0
        val f = features(t)
        var dot = 0.0
        var fn = 0.0
        for ((k, v) in f) {
            fn += v * v
            dot += v * (taste.weights[k] ?: 0.0)
        }
        return dot / (taste.norm * sqrt(fn).coerceAtLeast(1e-9))
    }

    /** IMDb rating weighted by votes, so a 9.0 from 12 people does not beat an 8.1 from 500000. 0..1. */
    fun quality(t: TitleFeatures): Double {
        val (r, v) = when {
            t.imdbRating != null && (t.imdbVotes ?: 0) > 0 -> t.imdbRating to (t.imdbVotes ?: 0)
            t.tmdbVotes > 0 -> t.tmdbRating to t.tmdbVotes
            else -> return 0.35
        }
        val m = 2500.0
        val c = 6.3
        val bayes = (v / (v + m)) * r + (m / (v + m)) * c
        return ((bayes - 4.0) / 5.0).coerceIn(0.0, 1.0)
    }

    fun freshness(t: TitleFeatures, nowMs: Long): Double {
        if (t.addedAtMs <= 0) return 0.0
        val days = max(0.0, (nowMs - t.addedAtMs) / 86_400_000.0)
        return exp(-days / 45.0)
    }

    /**
     * Top Picks. Score = taste similarity + links from TMDB recommendations of watched titles
     * + quality + freshness, minus already watched. Then re-ranked so one genre cannot fill the row.
     */
    fun topPicks(
        history: List<Interaction>,
        library: Map<Long, TitleFeatures>,
        nowMs: Long,
        count: Int = 30,
    ): List<Long> {
        val taste = taste(history, library, nowMs)
        // Anything already touched is out: finished, liked, disliked, in progress or abandoned.
        val seen = history.map { it.titleId }.toSet()
        val linkScore = HashMap<Long, Double>()
        for (h in history) {
            if (h.signal.weight <= 0) continue
            val t = library[h.titleId] ?: continue
            t.links.forEachIndexed { i, id -> linkScore.merge(id, h.signal.weight / (1.0 + i * 0.15), Double::plus) }
        }
        val maxLink = linkScore.values.maxOrNull()?.coerceAtLeast(1.0) ?: 1.0
        val scored = library.values.asSequence()
            .filter { it.id !in seen }
            .map { t ->
                val sim = similarity(taste, t)
                val link = (linkScore[t.id] ?: 0.0) / maxLink
                val pop = (ln(1 + t.popularity) / ln(1 + 500.0)).coerceIn(0.0, 1.0)
                val score = 0.48 * sim + 0.22 * link + 0.18 * quality(t) + 0.06 * freshness(t, nowMs) + 0.06 * pop
                t to score
            }
            .filter { it.second > 0.05 }
            .sortedByDescending { it.second }
            .take(count * 4)
            .toList()
        return diversify(scored, count)
    }

    /** Greedy pick with a penalty for each already picked title that shares the main genre. */
    fun diversify(scored: List<Pair<TitleFeatures, Double>>, count: Int): List<Long> {
        val left = scored.toMutableList()
        val out = ArrayList<Long>()
        val genreCount = HashMap<String, Int>()
        while (out.size < count && left.isNotEmpty()) {
            var bestI = 0
            var bestS = Double.NEGATIVE_INFINITY
            for ((i, p) in left.withIndex()) {
                val g = p.first.genres.firstOrNull() ?: "?"
                val s = p.second - 0.06 * (genreCount[g] ?: 0)
                if (s > bestS) { bestS = s; bestI = i }
            }
            val pick = left.removeAt(bestI)
            out += pick.first.id
            val g = pick.first.genres.firstOrNull() ?: "?"
            genreCount.merge(g, 1, Int::plus)
        }
        return out
    }

    /** Cold start: trending and top rated from the library, with Bangla titles mixed in every third slot. */
    fun coldStart(trending: List<Long>, topRated: List<Long>, bangla: List<Long>, count: Int = 30): List<Long> {
        val out = LinkedHashSet<Long>()
        val its = listOf(trending.iterator(), topRated.iterator(), bangla.iterator())
        var i = 0
        var idle = 0
        while (out.size < count && idle < 3) {
            val it = its[i % 3]
            if (it.hasNext()) { out += it.next(); idle = 0 } else idle++
            i++
        }
        return out.toList()
    }

    /**
     * "Because You Watched X": TMDB recommendations of X that are in the library, minus what was
     * seen. TMDB lists about 40 titles for X but only a few of them are usually in this library,
     * so when [library] is given the row is filled up with the titles closest to X itself.
     */
    fun becauseYouWatched(
        x: TitleFeatures,
        seen: Set<Long>,
        count: Int = 20,
        library: Map<Long, TitleFeatures> = emptyMap(),
    ): List<Long> {
        val out = LinkedHashSet<Long>()
        x.links.filter { it != x.id && it !in seen }.forEach { if (out.size < count) out += it }
        if (out.size >= count || library.isEmpty()) return out.toList()
        val like = taste(listOf(Interaction(x.id, Signal.LIKED, 0)), mapOf(x.id to x), 0)
        library.values.asSequence()
            .filter { it.id != x.id && it.id !in seen && it.id !in out && it.isSeries == x.isSeries }
            // A shared genre keeps titles that only share the language and decade out of the row.
            .filter { t -> t.genres.any { it in x.genres } }
            .map { it to similarity(like, it) }
            .filter { it.second >= FILL_MIN }
            .sortedByDescending { it.second * 0.8 + quality(it.first) * 0.2 }
            .take(count - out.size)
            .forEach { out += it.first.id }
        return out.toList()
    }

    /** Real titles carry many keywords, so even close titles score about 0.2 to 0.4 here. */
    private const val FILL_MIN = 0.15
}
