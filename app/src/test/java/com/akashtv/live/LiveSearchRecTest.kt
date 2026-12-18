package com.akashtv.live

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.akashtv.core.text.Text
import com.akashtv.data.RecRepository
import com.akashtv.data.Settings
import com.akashtv.data.UserRepository
import com.akashtv.data.db.AppDatabase
import com.akashtv.data.db.Kind
import com.akashtv.data.db.TitleEntity
import com.akashtv.data.search.SearchItem
import com.akashtv.data.search.SearchRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Search and Top Picks on the fully enriched real library (Gate 5). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveSearchRecTest {

    private fun open(name: String): AppDatabase? {
        val full = File(LiveEnv.out, "full.db")
        if (!LiveEnv.enabled || !full.exists()) return null
        val file = File(LiveEnv.out, name)
        LiveEnv.deleteDb(file)
        full.copyTo(file, overwrite = true)
        return LiveEnv.openDb(ApplicationProvider.getApplicationContext<Application>(), file)
    }

    /** SPEC: a CAM, DVDScr or HDCAM copy is hidden when the title also has a proper copy. */
    @Test
    fun camCopiesAreHiddenNextToAProperCopy() = runBlocking {
        val db = open("versions.db")
        assumeTrue("run LiveFullEnrichTest first", db != null)
        db!!
        val all = db.catalog().allVods()
        val camTitles = all.filter { it.quality == "CAM" }.map { it.titleId }.distinct()
        var hidden = 0
        for (id in camTitles) {
            val copies = db.catalog().vodsOf(id)
            val shown = db.catalog().versionsOf(id)
            if (copies.any { it.quality != "CAM" }) {
                assertTrue("title $id", shown.none { it.quality == "CAM" } && shown.isNotEmpty())
                hidden += copies.count { it.quality == "CAM" }
            } else {
                assertEquals(copies.size, shown.size)
            }
        }
        println("CAM copies hidden next to a proper copy: $hidden (${all.filter { it.quality == "CAM" }.joinToString { it.name }})")
        assertTrue(hidden >= 1)
        db.close()
    }

    private fun titlesOf(items: List<SearchItem>) = items.filterIsInstance<SearchItem.Title>().map { it.title }

    @Test
    fun searchOnRealLibrary() = runBlocking {
        val db = open("search.db")
        assumeTrue("run LiveFullEnrichTest first", db != null)
        db!!
        val search = SearchRepository(db)
        val report = StringBuilder()
        fun log(s: String) { println(s); report.appendLine(s) }
        val t0 = System.currentTimeMillis()
        search.rebuild()
        log("index built in ${System.currentTimeMillis() - t0} ms")

        suspend fun top(q: String, n: Int = 8): List<TitleEntity> {
            val a = search.search(q)
            log("\"$q\" (${a.tookMs} ms${a.didYouMean?.let { d -> ", did you mean: $d" } ?: ""}): " +
                titlesOf(a.items).take(n).joinToString { it.name + (it.year?.let { y -> " ($y)" } ?: "") })
            return titlesOf(a.items).take(n)
        }

        // Typos.
        assertTrue(top("intersteller").first().name == "Interstellar")
        assertTrue(top("avangers").any { it.name.contains("Avengers") })

        // Actors and directors: pick real people from the library so the test follows the catalog.
        val people = db.openHelper.readableDatabase.query(
            "SELECT p.name, COUNT(*) n FROM title_person tp JOIN person p ON p.id = tp.personId WHERE tp.role = 0 AND tp.ord < 3 GROUP BY p.id ORDER BY n DESC LIMIT 4",
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        for (name in people + listOf("shakib khan", "christopher nolan")) {
            val hits = top(name)
            val ids = hits.map { it.id }
            val withPerson = db.titles().all().filter { t -> t.castNames?.contains(name, ignoreCase = true) == true || t.director.equals(name, true) }.map { it.id }.toSet()
            if (withPerson.isNotEmpty()) assertTrue("person search $name", ids.any { it in withPerson })
        }

        // Genres and languages.
        val korean = top("korean thriller")
        assertTrue(korean.isNotEmpty() && korean.take(5).all { it.originalLanguage == "ko" })
        val bnComedy = top("bangla comedy")
        assertTrue(bnComedy.take(5).count { (it.originalLanguage ?: it.langHint) == "bn" } >= 3)
        top("horror")

        // Bangla: Bengali script finds romanized titles, and romanized spellings find titles stored in Bengali script.
        val bangla = db.titles().all().filter { t -> t.originalLanguage == "bn" && t.originalTitle?.let(Text::hasBengali) == true && t.name.split(' ').size >= 2 }
        var scriptToLatin = 0
        for (t in bangla.take(12)) {
            val hits = top(t.originalTitle!!, 5)
            if (hits.any { it.id == t.id }) scriptToLatin++
        }
        log("Bengali script query finds the title: $scriptToLatin of ${bangla.take(12).size}")
        assertTrue(scriptToLatin >= 3)
        // Romanized query in a different spelling than the card name, built from the Bengali title.
        var latinToScript = 0
        for (t in bangla.take(12)) {
            val roman = Text.norm(t.originalTitle!!)
            if (roman == Text.norm(t.name)) continue
            val hits = top(roman, 5)
            if (hits.any { it.id == t.id }) latinToScript++
        }
        log("romanized spelling of the Bengali title finds it: $latinToScript")
        assertTrue(latinToScript >= 3)

        // A Bengali name with a hyphen, typed without it.
        val spider = db.titles().all().filter { it.name.startsWith("Spider-Man") }
        if (spider.isNotEmpty()) {
            for (q in listOf("spiderman", "স্পাইডারম্যান")) {
                val hits = top(q, 5)
                assertTrue("query $q", hits.any { h -> spider.any { it.id == h.id } })
            }
        }

        // Speed over many queries typed letter by letter.
        val times = ArrayList<Long>()
        for (word in listOf("interstellar", "shakib khan", "bhalobasha", "money heist", "korean thriller", "avengers")) {
            for (i in 1..word.length) times += search.search(word.take(i)).tookMs
        }
        times.sort()
        log("typing ${times.size} queries: median ${times[times.size / 2]} ms, p95 ${times[(times.size * 95) / 100]} ms, max ${times.last()} ms")
        assertTrue(times[(times.size * 95) / 100] < 150)

        File(LiveEnv.out, "search_report.txt").writeText(report.toString())
        db.close()
    }

    @Test
    fun topPicksFollowTaste() = runBlocking {
        val db = open("recs.db")
        assumeTrue("run LiveFullEnrichTest first", db != null)
        db!!
        val context = ApplicationProvider.getApplicationContext<Application>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val users = UserRepository(db, Settings(context))
        val me = users.profilesNow().firstOrNull() ?: users.create("Tester", 0)!!
        users.select(me.id)
        val recs = RecRepository(db, users, scope)
        val report = StringBuilder()
        fun log(s: String) { println(s); report.appendLine(s) }
        fun describe(t: TitleEntity) = "${t.name} (${t.year}, ${t.originalLanguage}, ${t.genres?.replace('|', '/')})"

        val before = recs.recompute(me.id)
        log("before (cold start ${before.coldStart}):")
        before.topPicks.take(15).forEach { log("  ${describe(it)}") }

        // Five Korean thrillers finished, two Bangla romances disliked.
        val all = db.titles().all().filter { it.tmdbId != null && it.kind == Kind.MOVIE }
        val finished = all.filter { it.originalLanguage == "ko" && it.genres?.contains("Thriller") == true }.sortedByDescending { it.imdbVotes ?: 0 }.take(5)
        val disliked = all.filter { it.originalLanguage == "bn" && it.genres?.contains("Romance") == true }.sortedByDescending { it.popularity ?: 0.0 }.take(2)
        assumeTrue("library has the titles for this check", finished.size == 5 && disliked.size == 2)
        for (t in finished) users.markWatched(t, emptyList())
        for (t in disliked) users.rate(t.id, -1)
        log("finished: ${finished.joinToString { it.name }}")
        log("disliked: ${disliked.joinToString { it.name }}")

        val after = recs.recompute(me.id)
        log("after (cold start ${after.coldStart}):")
        after.topPicks.take(15).forEach { log("  ${describe(it)}") }
        after.because.forEach { row -> log("because you watched ${row.source.name}: ${row.items.take(8).joinToString { it.name }}") }

        val top = after.topPicks.take(15)
        val koOrThriller = top.count { it.originalLanguage == "ko" || it.genres?.contains("Thriller") == true }
        val koBefore = before.topPicks.take(15).count { it.originalLanguage == "ko" || it.genres?.contains("Thriller") == true }
        val bnRomance = top.count { it.originalLanguage == "bn" && it.genres?.contains("Romance") == true }
        log("Korean or thriller in the first 15: before $koBefore, after $koOrThriller. Bangla romance after: $bnRomance")
        assertTrue(!after.coldStart)
        assertTrue(top.none { it.id in finished.map { f -> f.id } || it.id in disliked.map { d -> d.id } })
        assertTrue(koOrThriller > koBefore)
        assertTrue(after.because.isNotEmpty())

        File(LiveEnv.out, "recs_report.txt").writeText(report.toString())
        db.close()
    }
}
