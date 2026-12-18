package com.akashtv.core.match

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Replays real matches from the full Python run (tools/catalog/matcher.py, all movies and series).
 * match_cases.jsonl holds the query, the candidates the Python pool held at the end (the top 5
 * and every other one with a close title) and the Python scores. Plots and overviews are kept
 * only as their sets of long words, which is all the plot term reads.
 */
class MatcherTest {
    private class Case(
        val label: String,
        val name: String,
        val query: MatchQuery,
        val candidates: List<Candidate>,
        val pyScores: Map<Long, Double>,
        val pyAcceptable: Map<Long, Boolean>,
        val accepted: Boolean,
        val bestId: Long?,
        val confidence: Double,
        val topIds: List<Long>,
        /** Python steps run, "id" alone means the provider id was accepted on its own. */
        val tried: List<String>,
    )

    private fun JsonObject.str(k: String): String? = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.content
    private fun JsonObject.int(k: String): Int? = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.int
    private fun JsonObject.long(k: String): Long? = this[k]?.takeIf { it !is JsonNull }?.jsonPrimitive?.long
    private fun JsonObject.strings(k: String): List<String>? =
        (this[k] as? JsonArray)?.map { it.jsonPrimitive.content }

    private fun cases(): List<Case> {
        val text = javaClass.getResourceAsStream("/match/match_cases.jsonl")!!.bufferedReader(Charsets.UTF_8).readLines()
        return text.filter { it.isNotBlank() }.map { line ->
            val o = Json.parseToJsonElement(line).jsonObject
            val q = o["query"]!!.jsonObject
            val query = MatchQuery(
                title = q.str("title")!!,
                year = q.int("year"),
                originalTitle = q.str("originalTitle"),
                langHint = q.str("langHint"),
                runtimeMin = q.int("runtimeMin"),
                posterPath = q.str("posterPath"),
                isSeries = q["isSeries"]!!.jsonPrimitive.boolean,
                altTitle = q.str("altTitle"),
                nameLanguage = q.str("nameLanguage"),
                dubbed = q["dubbed"]!!.jsonPrimitive.boolean,
                plot = q.str("plot"),
                directors = q.strings("directors").orEmpty(),
                cast = q.strings("cast").orEmpty(),
                providerTmdbId = q.long("providerTmdbId"),
            )
            val cands = o["candidates"]!!.jsonArray.map { it.jsonObject }
            Case(
                label = o.str("case")!!,
                name = o.str("name")!!,
                query = query,
                candidates = cands.map { c ->
                    val alts = c.strings("altTitles")
                    Candidate(
                        tmdbId = c.long("id")!!,
                        title = c.str("title")!!,
                        originalTitle = c.str("originalTitle")!!,
                        year = c.int("year"),
                        language = c.str("lang"),
                        posterPath = c.str("poster"),
                        voteCount = c.int("votes") ?: 0,
                        altTitles = alts.orEmpty(),
                        runtimeMin = c.int("runtime"),
                        overview = c.str("overview"),
                        people = c.strings("people"),
                        posterPaths = c.strings("posters").orEmpty(),
                        detailed = alts != null,
                    )
                },
                pyScores = cands.associate { it.long("id")!! to it["pyScore"]!!.jsonPrimitive.double },
                pyAcceptable = cands.associate { it.long("id")!! to it["pyAcceptable"]!!.jsonPrimitive.boolean },
                accepted = o["accepted"]!!.jsonPrimitive.boolean,
                bestId = o.long("bestId"),
                confidence = o["confidence"]!!.jsonPrimitive.double,
                topIds = o["topIds"]!!.jsonArray.map { it.jsonPrimitive.long },
                tried = o["tried"]!!.jsonArray.map { it.jsonPrimitive.content },
            )
        }
    }

    @Test
    fun sameDecisionsAndScoresAsPython() {
        val all = cases()
        assertTrue("need at least 30 cases, got ${all.size}", all.size >= 30)
        assertTrue(all.any { it.accepted } && all.any { !it.accepted })
        val bad = ArrayList<String>()
        for (c in all) {
            if (c.tried == listOf("id")) {
                // Step 1: the provider id was checked on its own, before any search.
                val own = c.candidates.single()
                val s = Matcher.score(c.query, own)
                if (Matcher.validatesProviderId(c.query, own) != c.accepted) bad += "${c.name} [${c.label}]: provider id check differs"
                if (abs(s.score - c.pyScores.getValue(own.tmdbId)) > 0.01) bad += "${c.name} [${c.label}]: score want ${c.pyScores[own.tmdbId]} got ${s.score} ${s.parts}"
                if (abs(s.confidence - c.confidence) > 0.01) bad += "${c.name} [${c.label}]: confidence want ${c.confidence} got ${s.confidence}"
                continue
            }
            val r = Matcher.pick(c.query, c.candidates)
            if (r.accepted != c.accepted) bad += "${c.name} [${c.label}]: accepted want ${c.accepted} got ${r.accepted}"
            if (r.best?.candidate?.tmdbId != c.bestId) bad += "${c.name} [${c.label}]: best want ${c.bestId} got ${r.best?.candidate?.tmdbId}"
            if (r.top.map { it.candidate.tmdbId } != c.topIds) bad += "${c.name} [${c.label}]: top want ${c.topIds} got ${r.top.map { it.candidate.tmdbId }}"
            if (abs((r.best?.confidence ?: 0.0) - c.confidence) > 0.01) bad += "${c.name} [${c.label}]: confidence want ${c.confidence} got ${r.best?.confidence}"
            for (s in r.ranked) {
                val id = s.candidate.tmdbId
                val want = c.pyScores.getValue(id)
                if (abs(s.score - want) > 0.01) bad += "${c.name} [${c.label}]: $id score want $want got ${s.score} ${s.parts}"
                if (s.acceptable != c.pyAcceptable.getValue(id)) bad += "${c.name} [${c.label}]: $id acceptable want ${c.pyAcceptable[id]} got ${s.acceptable}"
            }
        }
        assertTrue("${bad.size} differences:\n" + bad.take(25).joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun providerIdCasesValidate() {
        val withId = cases().filter { it.tried == listOf("id") }
        assertTrue(withId.size >= 3)
        for (c in withId) {
            val own = c.candidates.first { it.tmdbId == c.query.providerTmdbId }
            assertTrue(c.name, Matcher.validatesProviderId(c.query.copy(providerTmdbId = null), own))
        }
    }

    @Test
    fun scoreTerms() {
        val q = MatchQuery(title = "Kantara", year = 2022, langHint = "bn", posterPath = "/p.jpg")
        val c = Candidate(1, "Kantara: A Legend", "Kantara", 2022, "kn", "/p.jpg", voteCount = 999)
        val s = Matcher.score(q, c)
        assertEquals(1.0, s.parts.sim, 0.0)
        assertEquals(0.20, s.parts.year, 0.0)
        assertEquals(-0.15, s.parts.lang, 0.0)
        assertEquals(0.40, s.parts.poster, 0.0)
        assertEquals(0.03, s.parts.popularity, 0.0)
        assertTrue(s.acceptable)
        // A dubbed name says nothing about the original language.
        assertEquals(0.0, Matcher.score(q.copy(dubbed = true), c).parts.lang, 0.0)
        // Year missing on one side.
        assertEquals(Matcher.YEAR_UNKNOWN, Matcher.score(q.copy(year = null), c).parts.year, 0.0)
    }

    @Test
    fun weakTitleNeedsSupport() {
        val q = MatchQuery(title = "Khowab", year = 2023, langHint = "bn")
        val c = Candidate(7, "Khowabnama", "Khowabnama", 2023, "bn", null, voteCount = 5)
        val s = Matcher.score(q, c)
        assertTrue(s.parts.sim < Matcher.WEAK_TITLE)
        assertFalse(s.acceptable)
    }

    @Test
    fun uniqueBonusOnlyForTheOnlyCloseTitle() {
        val q = MatchQuery(title = "Toofan", year = 2024, langHint = "bn")
        val one = Candidate(1, "Toofan", "Toofan", 2024, "bn", null)
        val other = Candidate(2, "Something Else", "Something Else", 2024, "bn", null)
        val r = Matcher.pick(q, listOf(other, one))
        assertEquals(1L, r.best!!.candidate.tmdbId)
        assertEquals(Matcher.UNIQUE_BONUS, r.best!!.parts.unique, 0.0)
        val twin = Candidate(3, "Toofan", "Toofan", 2023, "bn", null)
        val r2 = Matcher.pick(q, listOf(one, twin))
        assertEquals(0.0, r2.best!!.parts.unique, 0.0)
    }

    @Test
    fun helpers() {
        assertEquals("Shedin", Matcher.firstWordQuery("Shedin Chilo Shukrobar"))
        assertNull(Matcher.firstWordQuery("Ali"))
        assertNull(Matcher.firstWordQuery("Sir Returns"))
        val q = MatchQuery(title = "Rajkahini", year = 2015, originalTitle = "Rajkahini", altTitle = "Tale of Kings")
        assertEquals(listOf("Rajkahini", "Tale of Kings"), Matcher.names(q))
        assertEquals(
            listOf("Rajkahini" to 2015, "Rajkahini" to null, "Tale of Kings" to 2015, "Tale of Kings" to null),
            Matcher.searchQueries(q),
        )
        val p = MatchQuery(title = "X", year = null, directors = listOf("D1", "D2", "D3"), cast = listOf("C1", "D1", "C2", "C3", "C4"))
        assertEquals(listOf("D1", "D2", "C1", "C2", "C3"), Matcher.creditNames(p))
        assertEquals(listOf("D1", "C1"), Matcher.creditLookupNames(p))
        assertEquals(listOf("A", "B C"), Matcher.splitNames(" A, B C ,, "))
        assertEquals("cafe and creme", Matcher.norm("Café & Crème"))
        assertEquals(1.0, Matcher.titleSim("Devara : Part 1", "Devara: Part 1"), 1e-9)
    }

    @Test
    fun refineRule() {
        val q = MatchQuery(title = "Live", year = 2023)
        val a = Candidate(1, "Live", "Live", 2023, "bn", null)
        val b = Candidate(2, "Live", "Live", 2023, "en", null)
        val r = Matcher.pick(q, listOf(a, b))
        // Two equal titles: a close tie, so details are needed.
        assertTrue(Matcher.needsRefine(r))
        assertEquals(listOf(1L, 2L), Matcher.refineTargets(r).map { it.tmdbId })
    }

    @Test
    fun spelledOutSymbolsMatchTheRealTitle() {
        assertEquals("X=Prem", Matcher.symbolForm("X Equals To Prem"))
        assertEquals("1+1", Matcher.symbolForm("1 Plus 1"))
        assertNull(Matcher.symbolForm("Prem Ki Bujhini"))
        val q = MatchQuery(title = "X Equals To Prem", year = 2022, langHint = "bn")
        assertTrue(Matcher.searchQueries(q).contains("X=Prem" to 2022))
        // TMDB 845856, the 2022 Kolkata film.
        val c = Candidate(845856, "X=Prem", "এক্স=প্রেম", 2022, "bn", null)
        val r = Matcher.pick(q, listOf(c))
        assertTrue(r.accepted)
    }

    @Test
    fun banglaRetryFindsOtherSpellings() {
        val q = MatchQuery(title = "Poran Jai Jolia Re", year = 2009, langHint = "bn")
        val tries = Matcher.banglaRetryQueries(q)
        assertTrue(tries.toString(), tries.contains("Paran Jai Jalia Re" to 2009))
        assertTrue(tries.toString(), tries.contains("Poran Jai Joliya Re" to 2009))
        // The two word search is the one that finds it on TMDB.
        assertTrue(tries.toString(), tries.contains("Paran Jai" to 2009))
        assertTrue(Matcher.searchQueries(q).none { it in tries })
        assertTrue(Matcher.banglaRetryQueries(MatchQuery("Mishawr Rawhoshyo", 2013)).any { it.first == "Mishor Rohoshyo" })
        assertTrue(Matcher.banglaRetryQueries(MatchQuery("Chondro Kotha", 2003)).any { it.first.equals("Chandrakatha", ignoreCase = true) })

        // What TMDB holds for the five titles, and each one is accepted with the catalog name.
        val cases = listOf(
            MatchQuery("Poran Jai Jolia Re", 2009, langHint = "bn") to Candidate(528428, "Paran Jai Jaliya Re", "পরান যায় জ্বলিয়া রে", 2009, "bn", null),
            MatchQuery("Chhutir Ghonta", 1980, langHint = "bn") to Candidate(685060, "When the Bell Rang", "ছুটির ঘন্টা", 1980, "bn", null, altTitles = listOf("Chhutir Ghonta"), detailed = true),
            MatchQuery("Mishawr Rawhoshyo", 2013, langHint = "bn") to Candidate(256457, "The Egyptian Mystery", "মিশর রহস্য", 2013, "bn", null, altTitles = listOf("Mishawr Rawhoshyo"), detailed = true),
            MatchQuery("X Equals To Prem", 2022, langHint = "bn") to Candidate(845856, "X=Prem", "এক্স=প্রেম", 2022, "bn", null),
        )
        for ((query, cand) in cases) assertTrue(query.title, Matcher.pick(query, listOf(cand)).accepted)
    }
}
