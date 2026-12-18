package com.akashtv.live

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.akashtv.core.catalog.CatalogType
import com.akashtv.core.catalog.HiddenCategories
import com.akashtv.core.text.Text
import com.akashtv.core.text.TitleCleaner
import com.akashtv.core.xtream.XLive
import com.akashtv.core.xtream.XVod
import com.akashtv.data.db.AppDatabase
import com.akashtv.data.db.CategoryEntity
import com.akashtv.data.db.ChannelEntity
import com.akashtv.data.db.Kind
import com.akashtv.data.db.TitleEntity
import com.akashtv.data.db.VodEntity
import com.akashtv.data.search.FtsText
import com.akashtv.data.search.SearchItem
import com.akashtv.data.search.SearchRepository
import com.akashtv.data.sync.CatalogSync
import com.akashtv.data.sync.SyncStats
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Full sync of the real catalog (Gate 2) and the dropped categories check (SPEC 4.7).
 * Leaves the synced database in app/build/live for the enrichment test.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class LiveCatalogTest {

    private fun AppDatabase.count(sql: String): Int =
        openHelper.readableDatabase.query(sql).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }

    private fun AppDatabase.rows(sql: String): List<List<String?>> =
        openHelper.readableDatabase.query(sql).use { c ->
            buildList { while (c.moveToNext()) add((0 until c.columnCount).map { c.getString(it) }) }
        }

    private fun inList(ids: Collection<String>) = ids.joinToString(",") { "'" + it.replace("'", "''") + "'" }

    @Test
    fun fullSyncDropsHiddenCategories() = runBlocking {
        assumeTrue("live tests are off", LiveEnv.enabled)
        val context = ApplicationProvider.getApplicationContext<Application>()
        val dbFile = File(LiveEnv.out, "catalog.db")
        LiveEnv.deleteDb(dbFile)
        val db = LiveEnv.openDb(context, dbFile)
        val client = LiveEnv.xtream()
        val catalog = db.catalog()
        val report = StringBuilder()
        fun log(s: String) { println(s); report.appendLine(s) }

        // What the provider has in the dropped categories right now.
        val liveCats = client.liveCategories()
        val vodCats = client.vodCategories()
        val droppedLive = liveCats.filter { HiddenCategories.isDropped(CatalogType.LIVE, it.name) }
        val droppedVod = vodCats.filter { HiddenCategories.isDropped(CatalogType.MOVIE, it.name) }
        val droppedLiveIds = droppedLive.map { it.id }.toSet()
        val droppedVodIds = droppedVod.map { it.id }.toSet()
        assertEquals(9, droppedLive.size)
        assertEquals(listOf("Music"), droppedVod.map { it.name })

        val droppedChannels = ArrayList<XLive>()
        val keptChannelNames = HashSet<String>()
        client.forEachLive { if (it.categoryId in droppedLiveIds) droppedChannels += it else keptChannelNames += Text.norm(it.name) }
        val musicVods = ArrayList<XVod>()
        val keptVodTitles = HashSet<String>()
        client.forEachVod {
            if (it.categoryId in droppedVodIds) musicVods += it else keptVodTitles += Text.norm(TitleCleaner.clean(it.name).title)
        }
        log("provider now: ${droppedChannels.size} channels in ${droppedLive.size} dropped live categories, ${musicVods.size} movies in Music")

        // Rows stored from dropped categories by an older build. The next sync must delete them.
        val news = droppedLive.first { it.name.equals("News", true) }
        val oldChannel = droppedChannels.first { it.categoryId == news.id }
        val oldVod = musicVods.first()
        val oldClean = TitleCleaner.clean(oldVod.name)
        catalog.upsertCategories(listOf(CategoryEntity("live:${news.id}", Kind.LIVE, news.id, news.name, 99)))
        catalog.upsertChannels(listOf(ChannelEntity(oldChannel.streamId, oldChannel.num, oldChannel.name, oldChannel.icon, oldChannel.epgChannelId, oldChannel.categoryId, oldChannel.added, 0)))
        val oldTitle = TitleEntity(kind = Kind.MOVIE, groupKey = "m|old music row", name = oldClean.title, providerName = oldClean.title, categoryId = oldVod.categoryId)
        val oldTitleId = db.titles().insert(oldTitle)
        db.titles().upsertFts(FtsText.row(oldTitle.copy(id = oldTitleId), emptyList()))
        catalog.upsertVods(listOf(VodEntity(
            streamId = oldVod.streamId, name = oldVod.name, categoryId = oldVod.categoryId, container = "mp4", added = oldVod.added,
            firstSeen = 0, icon = null, plot = null, cast = null, director = null, genre = null, year = null, rating = null,
            runtimeMin = null, trailer = null, cleanTitle = oldClean.title, lang = null, dubbed = false, quality = null,
            versionLabel = "Original", groupKey = oldTitle.groupKey, titleId = oldTitleId, hash = 0,
        )))

        // First full sync.
        val sync = CatalogSync(db)
        val first: SyncStats = sync.run(client)
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").close()
        val sizeKb = (dbFile.length() + File(dbFile.path + "-wal").length()) / 1024
        log("first sync: ${first.ms} ms, ${first.titles} titles, ${first.liveKept} channels, ${first.vodKept} movies, ${first.seriesKept} series, database $sizeKb KB")
        log("dropped at sync: ${first.liveDropped} channels, ${first.vodDropped} movies, ${first.seriesDropped} series, ${first.categoriesDropped} categories, ${first.deleted} old rows deleted")

        // Nothing from a dropped category is stored.
        assertNull(catalog.channel(oldChannel.streamId))
        assertNull(catalog.vod(oldVod.streamId))
        assertNull(db.titles().get(oldTitleId))
        assertEquals(0, db.count("SELECT COUNT(*) FROM title_fts WHERE rowid = $oldTitleId"))
        assertEquals(0, db.count("SELECT COUNT(*) FROM channel WHERE categoryId IN (${inList(droppedLiveIds)})"))
        assertEquals(0, db.count("SELECT COUNT(*) FROM vod WHERE categoryId IN (${inList(droppedVodIds)})"))
        assertEquals(listOf("Bangla", "Sports", "Sports Football"), catalog.categories(Kind.LIVE).map { it.name })
        val movieCats = catalog.categories(Kind.MOVIE).map { it.name }
        assertFalse(movieCats.any { it.equals("Music", true) })
        assertTrue(movieCats.containsAll(listOf("Kolkata", "Hindi", "English")))
        assertTrue(catalog.categories(Kind.SERIES).map { it.name }.containsAll(listOf("Kolkata", "Hindi", "English")))
        assertEquals(first.liveKept, catalog.channelCount())
        log("categories kept: live ${catalog.categories(Kind.LIVE).map { it.name }}, movies $movieCats")

        // Every title waiting for TMDB has its sources only in kept categories, so the queue never sees a dropped item.
        val pending = db.titles().pendingIds()
        assertEquals(db.titles().count(), pending.size)
        assertEquals(0, db.count("SELECT COUNT(*) FROM title t WHERE (t.kind = 0 AND NOT EXISTS (SELECT 1 FROM vod v WHERE v.titleId = t.id)) OR (t.kind = 1 AND NOT EXISTS (SELECT 1 FROM series_src s WHERE s.titleId = t.id))"))
        val musicOnly = musicVods.map { TitleCleaner.clean(it.name).title }.filter { Text.norm(it) !in keptVodTitles }.distinct()
        val titleNames = db.titles().all().map { Text.norm(it.name) }.toHashSet()
        assertTrue(musicOnly.none { Text.norm(it) in titleNames })
        log("TMDB queue: ${pending.size} titles pending, none from Music (${musicOnly.size} Music-only titles checked)")

        // Search finds nothing from dropped categories.
        val search = SearchRepository(db)
        search.rebuild()
        val channelProbes = droppedChannels.filter { Text.norm(it.name) !in keptChannelNames && it.name.length >= 4 }.distinctBy { it.name }.take(8)
        for (ch in channelProbes) {
            val answer = search.search(ch.name)
            val hit = answer.items.filterIsInstance<SearchItem.Channel>().firstOrNull { it.channel.streamId == ch.streamId || Text.norm(it.channel.name) == Text.norm(ch.name) }
            assertNull("dropped channel found in search", hit)
        }
        val musicProbes = musicOnly.filter { it.length >= 4 }.take(8)
        for (name in musicProbes) {
            val answer = search.search(name)
            val hit = answer.items.filterIsInstance<SearchItem.Title>().firstOrNull { Text.norm(it.title.name) == Text.norm(name) }
            assertNull("Music title found in search", hit)
        }
        log("search probes with no hit: channels ${channelProbes.map { it.name }}, Music titles $musicProbes")

        // Second sync applies only changes.
        val second = sync.run(client)
        val total = second.liveKept + second.vodKept + second.seriesKept
        log("second sync: ${second.ms} ms, ${second.inserted} new, ${second.updated} changed, ${second.unchanged} unchanged of $total, ${second.deleted} deleted")
        assertTrue(second.unchanged >= total * 0.98)
        assertTrue("second sync ${second.ms} ms vs first ${first.ms} ms", second.ms < first.ms)

        // Duplicate merge examples: titles with more than one provider copy.
        val dupes = db.rows(
            "SELECT t.name, t.year, COUNT(*) AS n, GROUP_CONCAT(v.versionLabel || ' = ' || v.name, '  |  ') FROM title t JOIN vod v ON v.titleId = t.id " +
                "GROUP BY t.id HAVING n > 1 ORDER BY n DESC, t.name LIMIT 20",
        )
        val dupeCount = db.count("SELECT COUNT(*) FROM (SELECT titleId FROM vod GROUP BY titleId HAVING COUNT(*) > 1)")
        val seriesMerged = db.rows(
            "SELECT t.name, COUNT(*) AS n, GROUP_CONCAT(s.name, '  |  ') FROM title t JOIN series_src s ON s.titleId = t.id GROUP BY t.id HAVING n > 1 ORDER BY n DESC, t.name LIMIT 10",
        )
        log("movie titles with several copies before TMDB merging: $dupeCount")
        dupes.forEach { log("  ${it[0]} (${it[1] ?: "?"}): ${it[3]}") }
        log("series joined from several provider entries: ${seriesMerged.size} shown")
        seriesMerged.forEach { log("  ${it[0]}: ${it[2]}") }

        val summary = buildJsonObject {
            put("firstSyncMs", first.ms); put("secondSyncMs", second.ms); put("dbKb", sizeKb)
            put("titles", first.titles); put("channels", first.liveKept); put("movies", first.vodKept); put("series", first.seriesKept)
            put("droppedChannels", first.liveDropped); put("droppedMovies", first.vodDropped); put("droppedCategories", first.categoriesDropped)
            put("deletedOldRows", first.deleted); put("secondUnchanged", second.unchanged); put("secondInserted", second.inserted)
            put("movieTitlesWithCopies", dupeCount)
        }
        File(LiveEnv.out, "sync_summary.json").writeText(Json { prettyPrint = true }.encodeToString(kotlinx.serialization.json.JsonObject.serializer(), summary))
        File(LiveEnv.out, "sync_report.txt").writeText(report.toString())
        db.close()
    }
}
