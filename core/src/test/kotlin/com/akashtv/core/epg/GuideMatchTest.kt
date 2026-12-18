package com.akashtv.core.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GuideMatchTest {
    // The provider's own ids as they came from the real account.
    private val channels = listOf(
        GuideMatch.Channel(1, "Sport TV 1", "IONPlus"),
        GuideMatch.Channel(2, "Premier Sports 2", "IONPlus"),
        GuideMatch.Channel(3, "beIN SPORTS", "IONPlus"),
        GuideMatch.Channel(4, "WWE Network", "IONPlus"),
        GuideMatch.Channel(5, "Fox Cricket AU", "FS1"),
        GuideMatch.Channel(6, "Ligue 1", "FS1"),
        GuideMatch.Channel(7, "Star Sports Select 1 HD", "ts246"),
        GuideMatch.Channel(8, "LIVE MATCH 1", "ts246"),
        GuideMatch.Channel(9, "Sport TV 2", "PRMSPTV"),
        GuideMatch.Channel(10, "Sport TV 3", "3e.ie"),
        GuideMatch.Channel(11, "Sport TV 4", "ts812"),
        GuideMatch.Channel(12, "Jamuna TV", null),
        GuideMatch.Channel(13, "Jamuna TV (bkup)", null),
        GuideMatch.Channel(14, "Sky Sports Football", "SkySportsFootball.uk"),
    )
    private val byKey = channels.groupBy { it.key }
    private val shared = GuideMatch.sharedIds(channels)

    private fun cands(key: String, id: String, vararg names: String) =
        GuideMatch.candidates(key, id, names.toList(), channels, byKey, shared)

    @Test fun sharedProviderIdsAreNotTrusted() {
        assertEquals(setOf("ionplus", "fs1", "ts246"), shared)
        // The provider guide for "IONPlus" is an American channel. None of the seven get it.
        assertTrue(cands("provider|IONPlus", "IONPlus", "ION Plus").isEmpty())
        assertTrue(cands("provider|FS1", "FS1", "Fox Sports 1").isEmpty())
        // An id used by one channel still counts when the names fit.
        assertEquals(listOf(14L), cands("provider|SkySportsFootball.uk", "SkySportsFootball.uk", "Sky Sports Football").map { it.channelId }.distinct())
        // A lone id whose guide name does not fit is not trusted either.
        assertTrue(cands("provider|ts812", "ts812", "Colors Bangla").isEmpty())
    }

    @Test fun channelsAreMatchedByCleanedName() {
        assertEquals(listOf(1L), cands("pt|SPORT.TV1.HD.pt", "SPORT.TV1.HD.pt", "SPORT TV1 HD").map { it.channelId }.distinct())
        assertEquals(listOf(3L), cands("au|beIN.Sports.au", "beIN.Sports.au", "beIN Sports").map { it.channelId }.distinct())
        // "SPORT TV+" carries no number, so no Sport TV 1 to 4 takes it.
        assertTrue(cands("pt|SPORT.TV+.HD.pt", "SPORT.TV+.HD.pt", "SPORT TV+ HD").isEmpty())
    }

    @Test fun twoChannelsNeverShareAGuideUnlessTheyAreCopies() {
        val all = cands("pt|tv1", "SPORT.TV1.HD.pt", "SPORT TV1 HD") +
            cands("pt|tv2", "SPORT.TV2.HD.pt", "SPORT TV2 HD") +
            cands("in|jamuna", "Jamuna.TV.bd", "Jamuna TV") +
            // A made up guide whose name fits two different channels the same way.
            listOf(GuideMatch.Candidate(7, "in|select1", 98), GuideMatch.Candidate(8, "in|select1", 90))
        val chosen = GuideMatch.choose(channels, all) { 10 }
        assertEquals("pt|tv1", chosen[1]); assertEquals("pt|tv2", chosen[9])
        assertNull(chosen[10]); assertNull(chosen[11])
        // Jamuna TV and its backup are the same channel, so they share.
        assertEquals("in|jamuna", chosen[12]); assertEquals("in|jamuna", chosen[13])
        // The better fit keeps the guide, the other channel goes without.
        assertEquals("in|select1", chosen[7]); assertNull(chosen[8])
        val users = chosen.entries.groupBy({ it.value }, { channels.first { c -> c.id == it.key }.key })
        for ((g, keys) in users) assertEquals(g, 1, keys.distinct().size)
    }

    @Test fun nameFitNeedsTheSameNumber() {
        assertTrue(GuideMatch.nameFits("Sky Sports Football", "Sky Sports Football HD"))
        assertFalse(GuideMatch.nameFits("Sport TV 1", "Sport TV 2"))
        assertFalse(GuideMatch.nameFits("Premier Sports 2", "ION Plus"))
    }
}
