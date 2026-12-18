package com.akashtv.core.dedup

import com.akashtv.core.text.TitleCleaner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class VersionsTest {
    private fun key(raw: String, lang: String?) = Versions.groupKey(TitleCleaner.clean(raw), isSeries = false, categoryLang = lang)

    @Test fun copiesOfOneFilmShareAKey() {
        // Real pairs from the catalog that sync joins into one card.
        assertEquals(key("Eagle (Hindi) (2024)", "hi"), key("Eagle (2024)", "hi"))
        assertEquals(key("Jawan (2023) DVDScr", "hi"), key("Jawan (2023)", "hi"))
        assertEquals(key("Password 2019", "bn"), key("Password (2019)", "bn"))
        assertEquals(key("Beast (2022) Hindi-Tamil Dual Audio", "hi"), key("Beast (2022) Hindi", "hi"))
    }

    @Test fun sameNameInAnotherLanguageStaysApart() {
        // "Live (2023)" in the Bangla and Hindi categories are two different films.
        assertNotEquals(key("Live (2023)", "bn"), key("Live (2023)", "hi"))
        assertNotEquals(key("Dune (2021)", "en"), key("Dune (1984)", "en"))
    }

    @Test fun labels() {
        assertEquals("Hindi dubbed", Versions.label(TitleCleaner.clean("Train to Busan (2016) Hindi Dubbed"), "mkv"))
        assertEquals("Original", Versions.label(TitleCleaner.clean("Train to Busan (2016)"), "mp4"))
        assertEquals("Original (TS)", Versions.label(TitleCleaner.clean("Train to Busan (2016)"), "ts"))
        assertEquals("Multi audio", Versions.languageName("mul"))
        assertEquals("Hindi + Tamil", Versions.languageName("hi+ta"))
    }

    @Test fun originalAudioAndBestQualityFirst() {
        val list = listOf(
            1L to TitleCleaner.clean("Kantara (2022) Hindi Dubbed 4K"),
            2L to TitleCleaner.clean("Kantara (2022) HD"),
            3L to TitleCleaner.clean("Kantara (2022) 4K"),
        )
        assertEquals(listOf(3L, 2L, 1L), Versions.defaultOrder(list))
    }
}
