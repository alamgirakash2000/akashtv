package com.akashtv.live

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.akashtv.core.tmdb.RateLimiter
import com.akashtv.core.tmdb.TmdbClient
import com.akashtv.data.db.EnrichState
import com.akashtv.data.enrich.Enricher
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Gives every Bangla title that found no match in full.db another try with the new spellings,
 * the way the app does once after an update, and checks the five titles Akash named.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveBanglaRetryTest {

    @Test
    fun unmatchedBanglaTitlesGetAnotherTry() = runBlocking {
        assumeTrue("live tests are off", LiveEnv.enabled)
        val full = File(LiveEnv.out, "full.db")
        assumeTrue("run LiveFullEnrichTest first", full.exists())
        val dbFile = File(LiveEnv.out, "retry.db")
        LiveEnv.deleteDb(dbFile)
        full.copyTo(dbFile, overwrite = true)

        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = LiveEnv.openDb(context, dbFile)
        val client = LiveEnv.xtream()
        val tmdb = TmdbClient(LiveEnv.tmdbKey(), LiveEnv.http, RateLimiter(20))
        assumeTrue("no TMDB key", tmdb.enabled)
        val enricher = Enricher(db, tmdb) { client }
        val report = StringBuilder()
        fun log(s: String) { println(s); report.appendLine(s) }

        val bn = db.titles().all().filter { it.langHint == "bn" }
        val before = bn.count { it.tmdbId != null }
        val reset = db.titles().retryNoMatch("bn")
        val retry = db.titles().pendingIds()
        val t0 = System.currentTimeMillis()
        for (id in retry) enricher.enrich(id)
        val after = db.titles().all().filter { it.langHint == "bn" }
        val found = after.filter { it.id in retry && it.tmdbId != null }
        log("bangla titles: ${bn.size}, matched before $before, retried $reset in ${(System.currentTimeMillis() - t0) / 1000} s with ${tmdb.requestCount} TMDB requests")
        log("matched now ${after.count { it.tmdbId != null }} (${"%.1f".format(after.count { it.tmdbId != null } * 100.0 / after.size)}%), new matches ${found.size}:")
        found.forEach { log("  ${it.providerName} (${it.year}) -> ${it.tmdbId} ${it.name}") }
        val still = after.filter { it.id in retry && it.enrichState == EnrichState.NO_MATCH }
        log("still no match: ${still.size}")
        still.forEach { log("  ${it.providerName} (${it.year})") }

        val named = mapOf(
            "Chhutir Ghonta" to 685060L,
            "X Equals To Prem" to 845856L,
            "Mishawr Rawhoshyo" to 256457L,
            "Poran Jai Jolia Re" to 528428L,
            "Basu Poribar" to 700463L,
        )
        log("named titles:")
        val got = named.keys.associateWith { n -> after.firstOrNull { it.providerName == n }?.tmdbId }
        got.forEach { (n, id) -> log("  $n -> $id") }
        File(LiveEnv.out, "bangla_retry_report.txt").writeText(report.toString())
        db.close()
        assertEquals(named, got)
    }
}
