package com.akashtv.core.rec

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommenderTest {
    private val now = 1_800_000_000_000L
    private val day = 86_400_000L

    private fun t(id: Long, vararg genres: String, lang: String = "en", cast: List<String> = emptyList(), links: List<Long> = emptyList(), imdb: Double = 7.0, votes: Int = 50_000) =
        TitleFeatures(id = id, isSeries = false, genres = genres.toSet(), cast = cast, language = lang, year = 2015, runtimeMin = 120, imdbRating = imdb, imdbVotes = votes, links = links)

    private val library = listOf(
        t(1, "Science Fiction", "Adventure", cast = listOf("Matthew McConaughey"), links = listOf(2, 3)),
        t(2, "Science Fiction", "Drama"),
        t(3, "Science Fiction", "Thriller"),
        t(4, "Romance", "Drama", lang = "bn"),
        t(5, "Romance", "Comedy", lang = "bn"),
        t(6, "Horror"),
        t(7, "Science Fiction", "Action", cast = listOf("Matthew McConaughey")),
        t(8, "Animation", "Family", imdb = 9.4, votes = 15),
        t(9, "Animation", "Family", imdb = 8.1, votes = 400_000),
    ).associateBy { it.id }

    @Test fun likesPullSimilarTitlesUp() {
        val history = listOf(Interaction(1, Signal.FINISHED, now - day))
        val picks = Recommender.topPicks(history, library, now, count = 5)
        assertFalse("watched title is excluded", 1L in picks)
        assertTrue(picks.indexOf(2L) in 0..2)
        assertTrue(picks.indexOf(7L) in 0..3)
        assertTrue(picks.indexOf(6L).let { it < 0 || it > picks.indexOf(2L) })
    }

    @Test fun dislikesPushDown() {
        val base = listOf(Interaction(4, Signal.FINISHED, now - day))
        val withDislike = base + Interaction(5, Signal.DISLIKED, now)
        val a = Recommender.taste(base, library, now)
        val b = Recommender.taste(withDislike, library, now)
        assertTrue(Recommender.similarity(b, library.getValue(6)) <= Recommender.similarity(a, library.getValue(6)) + 1e-9)
        assertTrue(Recommender.similarity(b, library.getValue(5)) < Recommender.similarity(a, library.getValue(5)))
    }

    @Test fun ratingsNeedVotes() {
        assertTrue(Recommender.quality(library.getValue(9)) > Recommender.quality(library.getValue(8)))
    }

    @Test fun oneGenreCannotFillTheRow() {
        val scored = (1..10).map { TitleFeatures(it.toLong(), false, setOf("Action")) to 1.0 - it * 0.01 } +
            (11..13).map { TitleFeatures(it.toLong(), false, setOf("Drama")) to 0.8 }
        val row = Recommender.diversify(scored, 6)
        assertTrue(row.any { it >= 11 })
    }

    @Test fun coldStartMixesBangla() {
        val row = Recommender.coldStart(listOf(1, 2, 3), listOf(4, 5, 6), listOf(7, 8, 9), count = 6)
        assertEquals(listOf(1L, 4L, 7L, 2L, 5L, 8L), row)
    }

    @Test fun becauseYouWatchedUsesLinks() {
        assertEquals(listOf(3L), Recommender.becauseYouWatched(library.getValue(1), seen = setOf(2L)))
    }

    @Test fun becauseYouWatchedFillsUpWithCloseTitles() {
        val row = Recommender.becauseYouWatched(library.getValue(1), seen = setOf(1L), count = 5, library = library)
        assertEquals(listOf(2L, 3L), row.take(2)) // TMDB links first
        assertTrue(7L in row) // same genre and the same lead actor
        assertFalse(4L in row) // a Bangla romance has nothing in common with it
        assertFalse(1L in row)
    }
}
