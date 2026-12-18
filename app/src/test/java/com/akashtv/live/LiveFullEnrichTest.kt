package com.akashtv.live

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.akashtv.core.tmdb.RateLimiter
import com.akashtv.core.tmdb.TmdbClient
import com.akashtv.data.db.EnrichState
import com.akashtv.data.db.Kind
import com.akashtv.data.db.MatchSource
import com.akashtv.data.enrich.Enricher
import com.akashtv.data.sync.MetaSync
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

/**
 * Enriches the whole synced catalog with the app's own code, the way the stick does it in the
 * background, and reports the real match rate. Leaves app/build/live/full.db for the search
 * and recommendation tests.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveFullEnrichTest {

    @Test
    fun enrichWholeCatalog() = runBlocking {
        assumeTrue("live tests are off", LiveEnv.enabled)
        val synced = File(LiveEnv.out, "catalog.db")
        assumeTrue("run LiveCatalogTest first", synced.exists())
        val dbFile = File(LiveEnv.out, "full.db")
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
        val before = all.groupBy { it.kind }.mapValues { it.value.size }
        val done = AtomicInteger()
        val t0 = System.currentTimeMillis()
        val gate = Semaphore(3)
        all.sortedByDescending { it.addedAt }.map { t ->
            async {
                gate.withPermit {
                    enricher.enrich(t.id)
                    val n = done.incrementAndGet()
                    if (n % 500 == 0) println("  $n of ${all.size} after ${(System.currentTimeMillis() - t0) / 1000} s")
                }
            }
        }.awaitAll()
        val ms = System.currentTimeMillis() - t0
        log("enriched ${all.size} titles in ${ms / 1000} s (${ms / all.size} ms per title with 3 workers, ${tmdb.requestCount} TMDB requests)")

        val after = db.titles().all()
        val cats = db.catalog().allCategories().associate { (it.type to it.providerId) to it.name }
        for (kind in listOf(Kind.MOVIE, Kind.SERIES)) {
            val list = after.filter { it.kind == kind }
            val matched = list.count { it.tmdbId != null }
            val failed = list.count { it.enrichState == EnrichState.FAILED }
            val label = if (kind == Kind.MOVIE) "movies" else "series"
            log("$label: ${before[kind]} cards before matching, ${list.size} after merging, $matched matched (${"%.1f".format(matched * 100.0 / list.size)}%), $failed failed on the network")
            val byCat = list.groupBy { cats[kind to it.categoryId] ?: "?" }
            byCat.toSortedMap().forEach { (cat, l) ->
                log("  $cat: ${l.count { it.tmdbId != null }} of ${l.size}")
            }
        }
        val sources = after.filter { it.tmdbId != null }.groupBy { it.matchSource }.mapValues { it.value.size }
        log("by source: provider id ${sources[MatchSource.PROVIDER_ID] ?: 0}, search ${sources[MatchSource.SEARCH] ?: 0}, people ${sources[MatchSource.PEOPLE] ?: 0}")

        val meta = MetaSync(db, LiveEnv.http, tmdb)
        val rated = meta.imdb()
        val trending = meta.trending()
        log("IMDb ratings for $rated titles, $trending trending titles in the library")

        val matchedRate = after.count { it.tmdbId != null } * 100.0 / after.size
        File(LiveEnv.out, "full_enrich_report.txt").writeText(report.toString())
        db.close()
        assertTrue("match rate $matchedRate", matchedRate >= 95.0)
    }
}
