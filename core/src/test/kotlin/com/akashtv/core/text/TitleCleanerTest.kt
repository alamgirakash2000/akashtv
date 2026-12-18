package com.akashtv.core.text

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every row of cleaner_expected.tsv was written by tools/catalog/cleaner.py. Kotlin must give the same. */
class TitleCleanerTest {
    private fun lines(name: String): List<String> =
        javaClass.getResourceAsStream("/names/$name")!!.bufferedReader(Charsets.UTF_8).readLines().filter { it.isNotEmpty() }

    private fun row(c: CleanTitle): List<String> = listOf(
        c.title,
        c.year?.toString() ?: "",
        c.language ?: "",
        if (c.dubbed) "1" else "0",
        c.season?.toString() ?: "",
        c.part?.toString() ?: "",
        c.quality ?: "",
        c.alt ?: "",
    )

    @Test
    fun sameAsPythonOnEveryExpectedRow() {
        val all = lines("cleaner_expected.tsv")
        assertEquals(listOf("raw", "title", "year", "lang", "dubbed", "season", "part", "quality", "alt"), all[0].split('\t'))
        val rows = all.drop(1)
        assertTrue("need at least 400 rows, got ${rows.size}", rows.size >= 400)
        val bad = ArrayList<String>()
        for (line in rows) {
            val cells = line.split('\t')
            assertEquals("bad row: $line", 9, cells.size)
            val want = cells.drop(1)
            val got = row(TitleCleaner.clean(cells[0]))
            if (got != want) bad += "${cells[0]}\n  want $want\n  got  $got"
        }
        assertTrue("${bad.size} of ${rows.size} rows differ:\n" + bad.take(25).joinToString("\n"), bad.isEmpty())
    }

    @Test
    fun everyProviderNameGivesATitle() {
        for (n in lines("vod_names.txt") + lines("series_names.txt")) {
            val c = TitleCleaner.clean(n)
            assertTrue("empty title for $n", c.title.isNotBlank())
        }
    }

    @Test
    fun knownNames() {
        val a = TitleCleaner.clean("Ponniyin Selvan: Part I (2022) Hindi")
        assertEquals("Ponniyin Selvan: Part I", a.title)
        assertEquals(2022, a.year)
        assertEquals("hi", a.language)
        assertEquals(1, a.part)

        val b = TitleCleaner.clean("English Vinglish (2012)")
        assertEquals("English Vinglish", b.title)
        assertEquals(null, b.language)

        val c = TitleCleaner.clean("Rekka (2016) Tamil Bengali Dubbed")
        assertEquals("Rekka", c.title)
        assertEquals("bn", c.language)
        assertTrue(c.dubbed)

        val d = TitleCleaner.clean("Kota Factory [S2 added]")
        assertEquals("Kota Factory", d.title)
        assertEquals(null, d.season)
    }
}
