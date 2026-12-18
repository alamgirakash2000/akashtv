package com.akashtv.player

import com.akashtv.player.logic.TimeText
import com.akashtv.player.logic.TrackNames
import com.akashtv.player.logic.TrackNames.AudioFacts
import com.akashtv.player.logic.TrackNames.TextFacts
import com.akashtv.player.logic.TrackPick
import com.akashtv.player.logic.TrackRef
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TrackNamesTest {

    @Test
    fun banglaHindiEnglishAreWrittenOut() {
        assertEquals("Bangla", TrackNames.languageName("bn"))
        assertEquals("Bangla", TrackNames.languageName("ben"))
        assertEquals("Bangla", TrackNames.languageName("bn-BD"))
        assertEquals("Hindi", TrackNames.languageName("hin"))
        assertEquals("English", TrackNames.languageName("eng"))
        assertEquals("English", TrackNames.languageName("en-US"))
        assertEquals("Portuguese (Brazil)", TrackNames.languageName("pt-BR"))
        assertEquals("German", TrackNames.languageName("ger"))
        assertNull(TrackNames.languageName("und"))
        assertNull(TrackNames.languageName(null))
    }

    @Test
    fun normalizeGivesTwoLetterCodes() {
        assertEquals("bn", TrackNames.normalize("ben"))
        assertEquals("bn", TrackNames.normalize("Bengali"))
        assertEquals("en", TrackNames.normalize("EN-gb"))
        assertNull(TrackNames.normalize("und"))
        assertNull(TrackNames.normalize(""))
    }

    @Test
    fun sixChannelsIsFivePointOne() {
        val labels = TrackNames.audioLabels(
            listOf(
                AudioFacts("en", null, 6, "audio/ac3"),
                AudioFacts("bn", null, 2, "audio/mp4a-latm"),
                AudioFacts("hi", null, 8, "audio/eac3"),
            ),
        )
        assertEquals(listOf("English 5.1", "Bangla", "Hindi 7.1"), labels)
    }

    @Test
    fun sameNamesGetTheCodecThenANumber() {
        val labels = TrackNames.audioLabels(
            listOf(
                AudioFacts("en", null, 2, "audio/mp4a-latm"),
                AudioFacts("en", null, 2, "audio/ac3"),
                AudioFacts("fr", null, 2, "audio/mp4a-latm"),
            ),
        )
        assertEquals(listOf("English (AAC)", "English (Dolby Digital)", "French"), labels)
        val twins = TrackNames.audioLabels(listOf(AudioFacts("en", null, 2, "audio/mp4a-latm"), AudioFacts("en", null, 2, "audio/mp4a-latm")))
        assertEquals(listOf("English (AAC) 1", "English (AAC) 2"), twins)
    }

    @Test
    fun originalTagOnlyWhenThereIsAChoice() {
        val two = TrackNames.audioLabels(listOf(AudioFacts("ko", null, 2, null), AudioFacts("en", null, 2, null)), originalLanguage = "ko")
        assertEquals(listOf("Korean [Original]", "English"), two)
        val one = TrackNames.audioLabels(listOf(AudioFacts("ko", null, 2, null)), originalLanguage = "ko")
        assertEquals(listOf("Korean"), one)
    }

    @Test
    fun badCodesFallBackToTheLabel() {
        val labels = TrackNames.audioLabels(
            listOf(
                AudioFacts("sp", "Spanish", 2, null),
                AudioFacts(null, null, 2, null),
                AudioFacts("en", "Commentary (eng)", 2, null),
            ),
        )
        assertEquals(listOf("Spanish", "Audio 2", "English Commentary"), labels)
    }

    @Test
    fun subtitleNames() {
        val labels = TrackNames.subtitleLabels(
            listOf(
                TextFacts("en", null, forced = false, closedCaptions = false),
                TextFacts("en", null, forced = true, closedCaptions = false),
                TextFacts("bn", null, forced = false, closedCaptions = false),
                TextFacts("en", "CC1", forced = false, closedCaptions = true),
            ),
        )
        assertEquals(listOf("English", "English (Forced)", "Bangla", "English [CC]"), labels)
    }

    @Test
    fun fileLabelsWithBracketsStayInOnePair() {
        // CAT on the real catalog has three English subtitle tracks like these.
        val labels = TrackNames.subtitleLabels(
            listOf(
                TextFacts("en", "English", forced = false, closedCaptions = false),
                TextFacts("en", "India (SDH)", forced = false, closedCaptions = false),
                TextFacts("en", "[Signs]", forced = false, closedCaptions = false),
            ),
        )
        assertEquals(listOf("English", "English (India, SDH)", "English (Signs)"), labels)
    }

    @Test
    fun subtitlesOnlyWhenTheAudioIsNotUnderstood() {
        val d = TrackDefaults()
        assertNull(TrackPick.subtitleLanguage(null, d, "en"))
        assertNull(TrackPick.subtitleLanguage(null, d, "ben"))
        assertEquals("en", TrackPick.subtitleLanguage(null, d, "hi"))
        assertEquals("en", TrackPick.subtitleLanguage(null, d, "kor"))
        // Unknown audio falls back to the original language of the title.
        assertEquals("en", TrackPick.subtitleLanguage(null, d.copy(originalLanguage = "ko"), null))
        assertNull(TrackPick.subtitleLanguage(null, d, null))
        assertNull(TrackPick.subtitleLanguage(null, d.copy(subtitleLanguage = null), "hi"))
        // A remembered choice always wins.
        assertNull(TrackPick.subtitleLanguage(TrackChoice(subtitlesOff = true), d, "hi"))
        assertEquals("fr", TrackPick.subtitleLanguage(TrackChoice(subtitleLanguage = "fre", subtitlesOff = false), d, "en"))
    }

    @Test
    fun preferredAudioFollowsChoiceThenOriginal() {
        val d = TrackDefaults(originalLanguage = "hi", audioLanguage = "en")
        assertEquals("de", TrackPick.preferredAudioLanguage(TrackChoice(audioLanguage = "ger"), d))
        assertEquals("hi", TrackPick.preferredAudioLanguage(null, d))
        assertEquals("en", TrackPick.preferredAudioLanguage(null, d.copy(preferOriginalAudio = false)))
        assertNull(TrackPick.preferredAudioLanguage(null, TrackDefaults()))
    }

    @Test
    fun bestMatchPrefersLabelInsideTheLanguage() {
        val tracks = listOf(
            TrackRef("en", "English"),
            TrackRef("en", "English 5.1"),
            TrackRef("de", "German"),
            TrackRef(null, "Director commentary"),
        )
        assertEquals(1, TrackPick.bestMatch(tracks, "eng", "English 5.1"))
        assertEquals(0, TrackPick.bestMatch(tracks, "en", "Something else"))
        assertEquals(2, TrackPick.bestMatch(tracks, "de", null))
        assertEquals(3, TrackPick.bestMatch(tracks, null, "Director commentary"))
        assertEquals(-1, TrackPick.bestMatch(tracks, "ja", null))
    }

    @Test
    fun timeLabels() {
        assertEquals("0:00", TimeText.clock(-5))
        assertEquals("0:09", TimeText.clock(9_999))
        assertEquals("42:07", TimeText.clock(42 * 60_000L + 7_000))
        assertEquals("1:02:33", TimeText.clock(3_753_000))
        assertEquals("+12:30", TimeText.signed(750_000))
        assertEquals("−1:05:00", TimeText.signed(-3_900_000))
        assertEquals("−34:10", TimeText.remaining(0, 34 * 60_000L + 10_000))
        assertEquals(1_000L + 600_000L, TimeText.endsAt(1_000, 0, 1_200_000, 2f))
    }
}
