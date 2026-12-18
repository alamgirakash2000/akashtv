package com.akashtv.core.series

import com.akashtv.core.text.TitleCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Every row of episode_expected.tsv was written by parse_episode in tools/catalog/cleaner.py.
 * Columns: raw, show, show_year, season, episode, episode_title.
 */
class EpisodeTitleTest {
    private fun rows(): List<List<String>> {
        val all = javaClass.getResourceAsStream("/names/episode_expected.tsv")!!
            .bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotEmpty() }
        assertEquals(listOf("raw", "show", "show_year", "season", "episode", "episode_title"), all[0].split('\t'))
        return all.drop(1).map { it.split('\t') }
    }

    @Test
    fun sameAsPythonOnEveryExpectedRow() {
        val rows = rows()
        assertTrue(rows.size >= 1000)
        val bad = ArrayList<String>()
        for (r in rows) {
            assertEquals("bad row: $r", 6, r.size)
            val (raw, show, showYear, season, episode, title) = r
            val nums = EpisodeFixer.numbersIn(raw)
            if (episode.isNotEmpty()) {
                if (nums != season.toInt() to episode.toInt()) bad += "$raw: numbers want S${season}E$episode got $nums"
            } else {
                if (nums != null) bad += "$raw: numbers want none got $nums"
                // No episode number: the name is the show, maybe with a season note.
                val c = TitleCleaner.clean(raw)
                if (c.title != show) bad += "$raw: show want '$show' got '${c.title}'"
                if ((c.year?.toString() ?: "") != showYear) bad += "$raw: year want '$showYear' got ${c.year}"
                if ((c.season?.toString() ?: "") != season) bad += "$raw: season want '$season' got ${c.season}"
            }
            val got = EpisodeFixer.cleanTitle(raw, show) ?: ""
            if (got != title) bad += "$raw: title want '$title' got '$got'"
        }
        assertTrue("${bad.size} problems in ${rows.size} rows:\n" + bad.take(25).joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun realEpisodeTitlesWithoutNumbersStay() {
        assertEquals("The Beginning", EpisodeFixer.cleanTitle("The Beginning", "Some Show"))
        assertEquals("The Beginning", EpisodeFixer.cleanTitle("Some Show - The Beginning", "Some Show"))
        assertEquals(null, EpisodeFixer.cleanTitle("Some Show - S02 Full", "Some Show (2023)"))
        assertEquals(null, EpisodeFixer.cleanTitle("Gangs of London - S01E03 - Episode 3", "Gangs of London"))
        assertEquals("Bird Shit", EpisodeFixer.cleanTitle("Class of '07 - S01E01 - Bird Shit", "Class of '07"))
    }

    private operator fun <T> List<T>.component6(): T = this[5]
}
