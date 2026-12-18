package com.akashtv.ui

import com.akashtv.data.HomeLayout
import com.akashtv.data.HomeRowIds
import com.akashtv.data.db.EpisodeEntity
import com.akashtv.data.db.VodEntity
import com.akashtv.data.db.WatchEntity
import com.akashtv.ui.browse.cleanCategoryName
import com.akashtv.ui.details.NextUp
import com.akashtv.ui.images.Images
import com.akashtv.ui.search.KeyboardInput
import com.akashtv.ui.settings.HomeOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class HomeOrderTest {
    @Test
    fun defaultOrderFollowsTheSpec() {
        assertEquals(
            listOf("continue", "football", "recent_movies", "recent_series", "top_picks", "trending", "top_rated", "because", "categories"),
            HomeLayout().order,
        )
    }

    @Test
    fun moveUpAndDown() {
        val l = HomeLayout()
        val up = HomeOrder.move(l, HomeRowIds.TRENDING, -1)
        assertEquals(listOf("continue", "football", "recent_movies", "recent_series", "trending", "top_picks", "top_rated", "because", "categories"), up.order)
        val down = HomeOrder.move(up, HomeRowIds.CONTINUE, 1)
        assertEquals("football", down.order[0])
        assertEquals("continue", down.order[1])
    }

    @Test
    fun rowsAtTheEdgeDoNotMove() {
        val l = HomeLayout()
        assertSame(l, HomeOrder.move(l, HomeRowIds.CONTINUE, -1))
        assertSame(l, HomeOrder.move(l, HomeRowIds.CATEGORIES, 1))
        assertSame(l, HomeOrder.move(l, "unknown", 1))
    }

    @Test
    fun toggleHidesAndShows() {
        val hidden = HomeOrder.toggle(HomeLayout(), HomeRowIds.TOP_RATED)
        assertEquals(setOf(HomeRowIds.TOP_RATED), hidden.hidden)
        assertEquals(emptySet<String>(), HomeOrder.toggle(hidden, HomeRowIds.TOP_RATED).hidden)
        assertEquals(HomeLayout(), HomeOrder.reset())
    }
}

class KeyboardInputTest {
    @Test
    fun keysTypeLowercase() {
        var t = ""
        for (c in "INTER") t = KeyboardInput.type(t, c)
        assertEquals("inter", t)
    }

    @Test
    fun spaceNeverLeadsOrDoubles() {
        assertEquals("", KeyboardInput.space(""))
        assertEquals("shakib ", KeyboardInput.space("shakib"))
        assertEquals("shakib ", KeyboardInput.space("shakib "))
    }

    @Test
    fun deleteAndClear() {
        assertEquals("avenger", KeyboardInput.delete("avengers"))
        assertEquals("", KeyboardInput.delete(""))
        assertEquals("", KeyboardInput.clear("anything"))
    }

    @Test
    fun lengthIsCapped() {
        var t = ""
        repeat(60) { t = KeyboardInput.type(t, 'A') }
        assertEquals(KeyboardInput.MAX, t.length)
        assertEquals(t, KeyboardInput.space(t))
    }

    @Test
    fun phoneKeyboardTextIsTidied() {
        assertEquals("korean thriller", KeyboardInput.fromField("  korean   thriller"))
        assertEquals("ভালোবাসা", KeyboardInput.fromField("ভালোবাসা"))
    }
}

class NextUpTest {
    private fun ep(id: Long, s: Int, e: Int) = EpisodeEntity(id, 1, 9, s, e, "Episode $e", null, null, 40, null, "mp4", 0, false, null)
    private val eps = listOf(ep(11, 1, 1), ep(12, 1, 2), ep(21, 2, 1), ep(22, 2, 2))

    /** Progress saved the way the player saves it: keyed by season and episode, not by the provider id. */
    private fun w(key: String, stream: Long, pos: Long, dur: Long, at: Long, done: Boolean = false): WatchEntity {
        if (key.startsWith("movie:")) return WatchEntity(1, com.akashtv.data.db.ContentKeys.movie(9), 9, 0, stream, null, null, pos, dur, at, done)
        val e = eps.first { it.id == stream }
        return WatchEntity(1, com.akashtv.data.db.ContentKeys.episode(9, e), 9, 1, stream, e.season, e.episode, pos, dur, at, done)
    }

    @Test
    fun episodeUploadedAgainUnderANewIdStillResumes() {
        val again = listOf(ep(111, 1, 1), ep(112, 1, 2), ep(121, 2, 1), ep(122, 2, 2))
        val t = NextUp.series(again, listOf(w("ep:21", 21, 600_000, 2_400_000, 10)))!!
        assertEquals("Resume S2 E1", t.label)
        assertEquals(121L, t.episode?.id)
    }

    @Test
    fun freshSeriesStartsAtTheFirstEpisode() {
        val t = NextUp.series(eps, emptyList())!!
        assertEquals("Play S1 E1", t.label)
        assertEquals(11L, t.episode?.id)
    }

    @Test
    fun episodeInProgressResumes() {
        val t = NextUp.series(eps, listOf(w("ep:21", 21, 600_000, 2_400_000, 10)))!!
        assertEquals("Resume S2 E1", t.label)
        assertEquals(600_000L, t.resumeMs)
    }

    @Test
    fun finishedEpisodeMovesToTheNextUnwatchedOne() {
        val watches = listOf(
            w("ep:12", 12, 2_400_000, 2_400_000, 20, done = true),
            w("ep:21", 21, 2_400_000, 2_400_000, 5, done = true),
        )
        val t = NextUp.series(eps, watches)!!
        assertEquals("Play S2 E2", t.label)
        assertEquals(22L, t.episode?.id)
    }

    @Test
    fun lastEpisodeFinishedGoesBackToTheStart() {
        val t = NextUp.series(eps, listOf(w("ep:22", 22, 2_400_000, 2_400_000, 30, done = true)))!!
        assertEquals("Play S1 E1", t.label)
    }

    @Test
    fun noEpisodesMeansNothingToPlay() {
        assertNull(NextUp.series(emptyList(), emptyList()))
    }

    private fun vod(id: Long) = VodEntity(
        streamId = id, name = "x", categoryId = null, container = "mkv", added = 0, firstSeen = 0, icon = null, plot = null,
        cast = null, director = null, genre = null, year = null, rating = null, runtimeMin = null, trailer = null,
        cleanTitle = "x", lang = null, dubbed = false, quality = null, versionLabel = "FHD", groupKey = "g", titleId = 9, hash = 0,
    )

    @Test
    fun movieResumesTheCopyThatWasPlaying() {
        val versions = listOf(vod(1), vod(2))
        val t = NextUp.movie(listOf(w("movie:2", 2, 3_753_000, 7_200_000, 50)), versions, versions[0])
        assertEquals("Resume 1:02:33", t.label)
        assertEquals(2L, t.vod?.streamId)
    }

    @Test
    fun movieBarelyStartedPlaysFromTheStart() {
        val versions = listOf(vod(1))
        val t = NextUp.movie(listOf(w("movie:1", 1, 10_000, 7_200_000, 50)), versions, versions[0])
        assertEquals("Play", t.label)
        assertEquals(0L, t.resumeMs)
    }
}

class SmallHelpersTest {
    @Test
    fun tmdbImagesAreResizedForTheScreen() {
        assertEquals("https://image.tmdb.org/t/p/w342/abc.jpg", Images.poster("https://image.tmdb.org/t/p/original/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w342/abc.jpg", Images.poster("/abc.jpg"))
        assertEquals("https://image.tmdb.org/t/p/w1280/b.jpg", Images.backdrop("https://image.tmdb.org/t/p/w1280/b.jpg"))
        assertEquals("http://panel.example/cover.png", Images.poster("http://panel.example/cover.png"))
        assertNull(Images.poster(""))
        assertNull(Images.poster(null))
    }

    @Test
    fun categoryNamesAreTidied() {
        assertEquals("Sports Football", cleanCategoryName("Sports | Football"))
        assertEquals("Bangla", cleanCategoryName("  Bangla "))
    }
}
