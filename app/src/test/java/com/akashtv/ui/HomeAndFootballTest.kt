package com.akashtv.ui

import android.app.Application
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.akashtv.data.ContinueItem
import com.akashtv.data.HomeLayout
import com.akashtv.data.HomeRow
import com.akashtv.data.HomeRowIds
import com.akashtv.data.LibraryRepository
import com.akashtv.data.LiveCard
import com.akashtv.data.RecRepository
import com.akashtv.data.Settings
import com.akashtv.data.UserRepository
import com.akashtv.data.db.AppDatabase
import com.akashtv.data.db.CategoryEntity
import com.akashtv.data.db.ChannelEntity
import com.akashtv.data.db.Kind
import com.akashtv.data.db.ProgrammeEntity
import com.akashtv.data.db.TitleEntity
import com.akashtv.ui.home.HomeStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class HomeAndFootballTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()

    private fun title(id: Long) = TitleEntity(id = id, kind = Kind.MOVIE, groupKey = "m|$id", name = "Title $id", providerName = "Title $id", categoryId = "1", addedAt = id)

    @Test
    fun homeOpensOnTheLastThingWatchedElseTopPicks() {
        val live = HomeRow.Live(HomeRowIds.FOOTBALL, "Football Live", listOf(LiveCard(ChannelEntity(1, 1, "Sky Sports Football", null, null, "29", 0, 0), null, null, null, "", 0f)))
        val cont = HomeRow.Continue(HomeRowIds.CONTINUE, "Continue Watching", listOf(ContinueItem(title(1), "movie:1", 1, 60_000, 600_000, null, null, 5)))
        val recent = HomeRow.Titles(HomeRowIds.RECENT_MOVIES, "Recently Added Movies", listOf(title(2)))
        val picks = HomeRow.Titles(HomeRowIds.TOP_PICKS, "Top Picks for You", listOf(title(3)))
        assertEquals(0, HomeStart.rowIndex(listOf(cont, live, recent, picks)))
        // No history: the Continue row is empty and hidden, Football Live comes first, Home still opens on Top Picks.
        assertEquals(2, HomeStart.rowIndex(listOf(live, recent, picks)))
        // Never on a channel, even with nothing else to show yet.
        assertEquals(1, HomeStart.rowIndex(listOf(live, recent)))
    }

    @Test
    fun savedLayoutsMoveToTheNewOrder() = runBlocking {
        val settings = Settings(context)
        val old = HomeLayout(order = listOf("football", "continue", "recent_movies", "recent_series", "top_picks", "trending", "top_rated", "because", "categories"), hidden = setOf("top_rated"), version = 1)
        settings.setHomeLayout(old)
        val now = settings.homeLayout.first()
        assertEquals(HomeRowIds.default, now.order)
        assertEquals(setOf("top_rated"), now.hidden)
        assertEquals(HomeRowIds.CONTINUE, now.order.first())
    }

    @Test
    fun footballLiveKeepsClubFootballAndOrdersItThroughTheDay() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val settings = Settings(context)
        val users = UserRepository(db, settings)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val library = LibraryRepository(db, users, RecRepository(db, users, scope), settings)
        val h = 3_600_000L
        val now = System.currentTimeMillis()
        db.catalog().upsertCategories(listOf(
            CategoryEntity("live:3", Kind.LIVE, "3", "Sports", 1),
            CategoryEntity("live:29", Kind.LIVE, "29", "Sports Football", 2),
        ))
        fun ch(id: Long, name: String, cat: String) = ChannelEntity(id, id.toInt(), name, null, null, cat, 0, 0, guideKey = "g|$id")
        db.catalog().upsertChannels(listOf(
            ch(1, "Sport TV 1", "29"),
            ch(2, "Star Sports Select 1 HD", "29"),
            ch(3, "Sky Sports Football", "29"),
            ch(4, "TNT Sport 1 HD", "29"),
            ch(5, "Star Sports 1 Hindi", "3"),
            ch(6, "ESPN", "29"),
            ch(7, "Fox Sports 1", "29"),
            ch(8, "WWE Network", "3"),
            ch(9, "Premier Sports 1", "29"),
        ))
        fun p(id: Long, title: String, startH: Double, desc: String? = null) =
            ProgrammeEntity("g|$id", now + (startH * h).toLong(), now + ((startH + 2) * h).toLong(), title, desc, null)
        db.guide().insert(listOf(
            p(1, "Liga Portugal Betclic: Benfica x Tondela (Direto)", -1.0),
            p(2, "Liverpool vs Brentford", -0.5, "Live coverage of the match."),
            p(3, "Sky Sports News", -1.0), p(3, "Arsenal v Chelsea", 2.0, "Premier League"),
            p(4, "UEFA Champions League: Real Madrid v Bayern", -0.5),
            p(5, "Arsenal v Chelsea", -0.5, "Premier League"),
            p(6, "SportsCenter", -0.5),
            p(7, "Fox NFL Kickoff", -0.5),
            p(8, "Raw", -0.5),
            p(9, "Live NHL Ice Hockey", -0.5),
        ))
        // Fox Sports 1 had a listed match in its guide three days ago, ESPN never did.
        settings.setFootballSeen(mapOf(7L to now - 3 * 24 * h))

        val row = library.footballRow(now)
        val names = row.map { it.channel.name }
        assertEquals(listOf("Star Sports Select 1 HD", "TNT Sport 1 HD", "Sky Sports Football", "Sport TV 1", "Fox Sports 1", "Premier Sports 1"), names)
        assertEquals("Live now: Liverpool vs Brentford", row[0].label)
        assertTrue(row[2].label, row[2].label.startsWith("Next: Arsenal vs Chelsea at "))
        assertFalse("Star Sports 1 Hindi" in names)
        assertFalse("WWE Network" in names)
        assertFalse("ESPN" in names)
        // Every channel still stays in its Live TV category.
        assertEquals(7, db.catalog().channelsIn("29").size)
        db.close()
    }
}
