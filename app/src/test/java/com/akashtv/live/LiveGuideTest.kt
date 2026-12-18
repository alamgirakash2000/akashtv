package com.akashtv.live

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.akashtv.data.LibraryRepository
import com.akashtv.data.RecRepository
import com.akashtv.data.Settings
import com.akashtv.data.UserRepository
import com.akashtv.data.db.Kind
import com.akashtv.core.epg.ChannelKeys
import com.akashtv.core.epg.GuideMatch
import com.akashtv.data.sync.GuideSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Guide mapping on the real channel list and the Football Live row built from it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveGuideTest {

    @Test
    fun guideAndFootballRow() = runBlocking {
        assumeTrue("live tests are off", LiveEnv.enabled)
        val synced = File(LiveEnv.out, "catalog.db")
        assumeTrue("run LiveCatalogTest first", synced.exists())
        val dbFile = File(LiveEnv.out, "guide.db")
        LiveEnv.deleteDb(dbFile)
        synced.copyTo(dbFile, overwrite = true)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val db = LiveEnv.openDb(context, dbFile)
        val report = StringBuilder()
        fun log(s: String) { println(s); report.appendLine(s) }

        val settings = Settings(context)
        settings.setFootballSeen(emptyMap())
        val stats = GuideSync(db, LiveEnv.http, settings).run(LiveEnv.xtream())
        log("guide: ${stats.mapped} of ${stats.channels} channels mapped, ${stats.programmes} programmes kept, ${stats.ms} ms")
        stats.bySource.forEach { (k, v) -> log("  $k: $v channels") }
        log("channels whose guide lists a Football Live match in the last or next 7 days: ${stats.footballChannels}")
        val names = db.catalog().allChannels().associate { it.streamId to it.name }
        stats.footballExamples.forEach { (id, t) -> log("  ${names[id]}: $t") }

        // Shared provider ids and who got which guide.
        val all = db.catalog().allChannels()
        val shared = GuideMatch.sharedIds(all.map { GuideMatch.Channel(it.streamId, it.name, it.epgId) })
        log("provider ids shared by different channels: ${shared.sorted()}")
        all.filter { it.epgId?.trim()?.lowercase() in shared }.sortedBy { it.epgId?.lowercase() }
            .forEach { log("  ${it.epgId} | ${it.name} -> ${it.guideKey ?: "(no guide)"}") }
        val sharing = all.filter { it.guideKey != null }.groupBy { it.guideKey!! }
            .filterValues { list -> list.map { ChannelKeys.key(it.name) }.distinct().size > 1 }
        log("guides shown on two different channels: ${sharing.size}")
        sharing.forEach { (k, list) -> log("  $k: ${list.joinToString { it.name }}") }
        log("Sport TV 1 to 4:")
        all.filter { it.name.startsWith("Sport TV") }.sortedBy { it.name }.forEach { log("  ${it.name} -> ${it.guideKey ?: "(no guide)"}") }

        val cats = db.catalog().categories(Kind.LIVE).associate { it.providerId to it.name }
        val byCat = db.catalog().allChannels().groupBy { cats[it.categoryId] ?: "?" }
        byCat.forEach { (cat, list) -> log("  $cat: ${list.count { it.guideKey != null }} of ${list.size} with a guide") }

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val users = UserRepository(db, settings)
        val library = LibraryRepository(db, users, RecRepository(db, users, scope), settings)
        val row = library.footballRow()
        val withText = row.count { it.label.isNotEmpty() }
        val liveMatches = row.count { it.label.startsWith("Live now") }
        log("Football Live row: ${row.size} channels, $withText with guide text, $liveMatches showing a match now")
        row.forEach { log("  [${it.tier}] ${it.channel.name}: ${it.label.ifEmpty { "(no guide)" }}${if (it.label.startsWith("Live") || it.label.startsWith("Now")) " ${(it.progress * 100).toInt()}%" else ""}") }
        val sportsChannels = db.catalog().categories(Kind.LIVE).filter { it.name.startsWith("Sports") }.flatMap { db.catalog().channelsIn(it.providerId) }
        val left = sportsChannels.filter { c -> row.none { it.channel.streamId == c.streamId } }.map { it.name }.sorted()
        log("left out of the row (still in Live TV): $left")

        File(LiveEnv.out, "guide_report.txt").writeText(report.toString())
        db.close()
        // Public guides cover sports channels well. Bangladeshi channels are in no public guide at all.
        val sports = byCat.filterKeys { it.startsWith("Sports") }.values.flatten()
        assertTrue(sports.count { it.guideKey != null } * 100 >= sports.size * 30)
        assertTrue(withText >= 5)
        // Two different channels never show the same guide.
        assertTrue(sharing.keys.toString(), sharing.isEmpty())
        // Sport TV 1 to 4 each have their own guide or none.
        val sportTv = all.filter { it.name.startsWith("Sport TV") }.mapNotNull { it.guideKey }
        assertTrue(sportTv.toString(), sportTv.size == sportTv.distinct().size)
        // Nothing from the never list, and the row is ordered by tier.
        val never = listOf("Star Sports 1 Hindi", "Star Sports Tamil", "Sony Six HD", "Sony Ten 1 HD", "Ten Cricket", "DD Sports", "Willow Cricket", "TSports", "A Sports HD", "PTV Sports", "Geo Super", "Sky Sports Cricket", "Sky Sports F1", "WWE Network", "NFL Network")
        assertTrue(row.none { it.channel.name in never })
        assertTrue(row.zipWithNext().all { (a, b) -> a.tier <= b.tier })
        assertTrue(row.any { it.channel.name == "Sky Sports Football" } && row.any { it.channel.name == "LIVE MATCH 1" })
    }
}
