package com.akashtv.core.catalog

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenCategoriesTest {
    // The provider's category names as they were on the day of the catalog dump.
    private val liveCats = listOf("Bangla", "Kolkata", "Sports", "Sports Football", "Hindi", "Hindi Movies", "Infotainment", "English", "Kids", "News", "Islamic", "US CommunityTV")
    private val movieCats = listOf("Bangla", "Kolkata", "Hindi", "English", "Others", "Music")
    private val seriesCats = listOf("Bangla", "Kolkata", "Hindi", "English", "Others")

    private fun kept(type: CatalogType, names: List<String>) = names.filterNot { HiddenCategories.isDropped(type, it) }

    @Test fun liveKeepsOnlyBanglaAndSports() {
        assertEquals(listOf("Bangla", "Sports", "Sports Football"), kept(CatalogType.LIVE, liveCats))
    }

    @Test fun moviesDropOnlyMusic() {
        assertEquals(listOf("Bangla", "Kolkata", "Hindi", "English", "Others"), kept(CatalogType.MOVIE, movieCats))
    }

    @Test fun seriesDropNothing() {
        assertEquals(seriesCats, kept(CatalogType.SERIES, seriesCats))
    }

    @Test fun sameNameDependsOnType() {
        for (name in listOf("Kolkata", "Hindi", "English")) {
            assertTrue(name, HiddenCategories.isDropped(CatalogType.LIVE, name))
            assertFalse(name, HiddenCategories.isDropped(CatalogType.MOVIE, name))
            assertFalse(name, HiddenCategories.isDropped(CatalogType.SERIES, name))
        }
        assertFalse(HiddenCategories.isDropped(CatalogType.LIVE, "Music"))
    }

    @Test fun caseAndSpacesDoNotMatter() {
        assertTrue(HiddenCategories.isDropped(CatalogType.LIVE, "  us   communitytv "))
        assertTrue(HiddenCategories.isDropped(CatalogType.LIVE, "HINDI MOVIES"))
        assertTrue(HiddenCategories.isDropped(CatalogType.MOVIE, "music"))
    }

    @Test fun newCategoriesShowAsNormal() {
        assertFalse(HiddenCategories.isDropped(CatalogType.LIVE, "Cricket"))
        assertFalse(HiddenCategories.isDropped(CatalogType.MOVIE, "Korean"))
        assertFalse(HiddenCategories.isDropped(CatalogType.LIVE, null))
    }
}
