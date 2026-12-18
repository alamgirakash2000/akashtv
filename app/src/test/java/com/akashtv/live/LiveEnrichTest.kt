package com.akashtv.live

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.akashtv.core.tmdb.RateLimiter
import com.akashtv.core.tmdb.TmdbClient
import com.akashtv.data.db.AppDatabase
import com.akashtv.data.db.Kind
import com.akashtv.data.db.MatchSource
import com.akashtv.data.enrich.Enricher
import com.akashtv.data.sync.MetaSync
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

/**
 * TMDB enrichment on a random sample of the synced catalog, run through the app's own Enricher.
 * The pick for each title is compared with the catalog study run (data/match_runs). Then the
 * IMDb ratings, the duplicate merge and the series fix are checked on the result.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveEnrichTest {

    private fun AppDatabase.rows(sql: String): List<List<String?>> =
        openHelper.readableDatabase.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }

    /** Accepted TMDB id per provider id from the study run, 0 when it found no match. */
    private fun study(file: String): Map<Long, Long> {
        val f = File(LiveEnv.root, "data/match_runs/$file")
        if (!f.exists()) return emptyMap()
        return f.readLines().filter { it.isNotBlank() }.associate { line ->
            val o = Json.parseToJsonElement(line).jsonObject
            o.getValue("id").jsonPrimitive.content.toLong() to (o["tmdb_id"]?.jsonPrimitive?.longOrNull ?: 0L)
        }
    }

    @Test
    fun enrichSample() = runBlocking {
        assumeTrue("live tests are off", LiveEnv.enabled)
        val synced = File(LiveEnv.out, "catalog.db")
        assumeTrue("run LiveCatalogTest first", synced.exists())
        val dbFile = File(LiveEnv.out, "enriched.db")
        LiveEnv.deleteDb(dbFile)
        synced.copyTo(dbFile, overwrite = true)

        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = LiveEnv.openDb(context, dbFile)
        val client = LiveEnv.xtream()
        val tmdb = TmdbClient(LiveEnv.tmdbKey(), LiveEnv.http, RateLimiter(20))
        assumeTrue("no TMDB key", tmdb.enabled)
        val enricher = Enricher(db, tmdb) { client }
        val report = StringBuilder()
        fun log(s: String) { println(s); report.appendLine(s) }

        val all = db.titles().all()
        val rnd = Random(17)
        val movies = all.filter { it.kind == Kind.MOVIE }.shuffled(rnd).take(160)
        val series = all.filter { it.kind == Kind.SERIES }.shuffled(rnd).take(50)
        val sample = movies + series
        // Provider ids per title, taken before enrichment because merging moves sources to another title.
        val sources = sample.associate { t ->
            t.id to if (t.kind == Kind.MOVIE) db.catalog().vodsOf(t.id).map { it.streamId } else db.catalog().seriesOf(t.id).map { it.seriesId }
        }

        val t0 = System.currentTimeMillis()
        val gate = Semaphore(3) // the app runs three enrichment workers
        sample.map { t -> async { gate.withPermit { enricher.enrich(t.id) } } }.awaitAll()
        val ms = System.currentTimeMillis() - t0
        log("enriched ${sample.size} titles in ${ms / 1000} s (${ms / sample.size} ms per title with 3 workers, ${tmdb.requestCount} TMDB requests)")

        // Match rate and agreement with the study run.
        val studyMovies = study("all_movies.jsonl")
        val studySeries = study("all_series.jsonl")
        var matched = 0; var compared = 0; var agree = 0
        val disagreements = ArrayList<String>()
        val bySource = HashMap<Int, Int>()
        for (t in sample) {
            val srcIds = sources.getValue(t.id)
            val nowId = srcIds.firstNotNullOfOrNull { if (t.kind == Kind.MOVIE) db.catalog().vod(it)?.titleId else db.catalog().seriesSrc(it)?.titleId }
            val now = nowId?.let { db.titles().get(it) } ?: continue
            if (now.tmdbId != null) { matched++; bySource.merge(now.matchSource, 1, Int::plus) }
            val ref = srcIds.firstNotNullOfOrNull { (if (t.kind == Kind.MOVIE) studyMovies else studySeries)[it] } ?: continue
            compared++
            if ((now.tmdbId ?: 0L) == ref) agree++ else disagreements += "${t.providerName}: app ${now.tmdbId ?: "no match"}, study ${if (ref == 0L) "no match" else ref.toString()}"
        }
        val rate = matched * 100.0 / sample.size
        log("matched $matched of ${sample.size} (${"%.1f".format(rate)}%), by source: search ${bySource[MatchSource.SEARCH] ?: 0}, provider id ${bySource[MatchSource.PROVIDER_ID] ?: 0}, people ${bySource[MatchSource.PEOPLE] ?: 0}")
        log("same pick as the study run: $agree of $compared")
        disagreements.take(20).forEach { log("  differs: $it") }
        assertTrue("match rate $rate", rate >= 90.0)
        assertTrue("agreement $agree of $compared", compared == 0 || agree * 100 >= compared * 95)

        // IMDb ratings for matched titles.
        val meta = MetaSync(db, LiveEnv.http, tmdb)
        val kept = meta.imdb()
        val rated = db.titles().all().filter { it.imdbRating != null }
        log("IMDb: $kept ratings kept, ${rated.size} titles rated, for example " +
            rated.sortedByDescending { it.imdbVotes ?: 0 }.take(5).joinToString { "${it.name} ${it.imdbRating} (${it.imdbVotes} votes)" })
        assertTrue(rated.isNotEmpty())
        val trending = meta.trending()
        log("trending this week in the library: $trending")

        // Duplicate merge: one title with copies from several provider entries.
        val merged = db.rows(
            "SELECT t.name, t.year, COUNT(*) AS n, GROUP_CONCAT(v.versionLabel || ' = ' || v.name, '  |  ') FROM title t JOIN vod v ON v.titleId = t.id " +
                "WHERE t.tmdbId IS NOT NULL GROUP BY t.id HAVING n > 1 ORDER BY n DESC, t.name LIMIT 15",
        )
        log("titles holding several provider copies: ${merged.size} shown")
        merged.forEach { log("  ${it[0]} (${it[1] ?: "?"}): ${it[3]}") }

        // Series fix on matched series: order, titles and stills.
        val fixedSeries = db.titles().all().filter { it.kind == Kind.SERIES && it.tmdbId != null }.take(8)
        var good = 0
        for (s in fixedSeries) {
            enricher.ensureEpisodes(s.id, force = true)
            val eps = db.episodes().ofTitle(s.id)
            if (eps.isEmpty()) continue
            val ordered = eps.zipWithNext().all { (a, b) -> a.season < b.season || (a.season == b.season && a.episode < b.episode) }
            val titled = eps.count { it.name.isNotBlank() && !it.name.matches(Regex("(?i)episode \\d+")) }
            val stills = eps.count { it.still != null }
            log("series ${s.name}: ${eps.size} episodes in ${eps.map { it.season }.distinct().size} seasons, ordered $ordered, $titled with titles, $stills with stills")
            eps.take(3).forEach { e -> log("    S${e.season} E${e.episode} ${e.name}${if (e.filledFromTmdb) " (TMDB)" else ""}") }
            if (ordered && titled * 2 >= eps.size) good++
        }
        assertTrue("series fixed $good", good >= 5)

        File(LiveEnv.out, "enrich_report.txt").writeText(report.toString())
        db.close()
    }

    /** The same film listed in two categories (for example Hindi and English) ends up as one card after matching. */
    @Test
    fun mergeAcrossCategories() = runBlocking {
        assumeTrue("live tests are off", LiveEnv.enabled)
        val synced = File(LiveEnv.out, "catalog.db")
        assumeTrue("run LiveCatalogTest first", synced.exists())
        val dbFile = File(LiveEnv.out, "merge.db")
        LiveEnv.deleteDb(dbFile)
        synced.copyTo(dbFile, overwrite = true)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = LiveEnv.openDb(context, dbFile)
        val client = LiveEnv.xtream()
        val tmdb = TmdbClient(LiveEnv.tmdbKey(), LiveEnv.http, RateLimiter(20))
        assumeTrue("no TMDB key", tmdb.enabled)
        val enricher = Enricher(db, tmdb) { client }
        val report = StringBuilder()
        fun log(s: String) { println(s); report.appendLine(s) }

        // Same clean name and year, different category language, so sync kept them apart.
        val groups = db.titles().all().filter { it.kind == Kind.MOVIE }
            .groupBy { com.akashtv.core.text.Text.norm(it.providerName) + "|" + (it.year ?: "") }
            .values.filter { g -> g.size >= 2 && g.map { it.langHint }.distinct().size >= 2 }
            .take(15)
        log("groups with the same name and year in different categories: ${groups.size}")
        var merged = 0
        for (g in groups) {
            val sources = g.associate { t -> t.id to db.catalog().vodsOf(t.id).map { it.streamId } }
            for (t in g) enricher.enrich(t.id)
            val after = sources.values.flatten().mapNotNull { db.catalog().vod(it)?.titleId }.distinct()
            val cats = sources.values.flatten().mapNotNull { db.catalog().vod(it) }.joinToString("  |  ") { "${it.versionLabel} = ${it.name} [category ${it.categoryId}]" }
            val cards = after.mapNotNull { db.titles().get(it) }
            val names = cards.joinToString(" and ") { "${it.name} (${it.year}, TMDB ${it.tmdbId})" }
            if (after.size == 1) merged++
            log("  ${if (after.size == 1) "merged" else "kept apart"}: $names: $cats")
            // Two cards may stay apart only when they really are different films.
            val ids = cards.mapNotNull { it.tmdbId }
            assertTrue("same TMDB id on two cards: $names", ids.size == ids.distinct().size)
        }
        log("merged $merged of ${groups.size} groups into one card, the rest are different films")
        assertTrue("merged $merged", merged >= 3)
        File(LiveEnv.out, "merge_report.txt").writeText(report.toString())
        db.close()
    }
}
