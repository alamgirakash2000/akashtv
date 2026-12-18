package com.akashtv.core.update

import org.junit.Test
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

class ReleasesTest {
    @Test
    fun ownerComesFromTheUpdateLink() {
        assertEquals("someone", Releases.owner("https://github.com/someone/AkashTV/releases/latest/download/AkashTV.apk"))
        // A repo made on the GitHub website may be named in lower case.
        assertEquals("someone", Releases.owner("https://github.com/someone/akashtv/releases/latest/download/AkashTV.apk"))
        assertNull(Releases.owner(""))
        assertNull(Releases.owner("https://example.com/AkashTV.apk"))
        assertNull(Releases.owner("https://github.com/someone/OtherApp/releases/latest/download/AkashTV.apk"))
        assertEquals("https://api.github.com/repos/someone/AkashTV/releases/latest", Releases.latestApi("someone"))
    }

    @Test
    fun newerTagsAreFoundByNumberNotByText() {
        assertTrue(Releases.isNewer("v1.0.1", "1.0.0"))
        assertTrue(Releases.isNewer("v1.1.0", "1.0.9"))
        assertTrue(Releases.isNewer("v1.10.0", "1.9.0"))
        assertTrue(Releases.isNewer("v2.0", "1.9.9"))
        assertFalse(Releases.isNewer("v1.0.0", "1.0.0"))
        assertFalse(Releases.isNewer("v1.0", "1.0.0"))
        assertFalse(Releases.isNewer("v0.9.9", "1.0.0"))
        assertFalse(Releases.isNewer("latest", "1.0.0"))
    }

    @Test
    fun tagIsReadFromTheApiAnswer() {
        assertEquals("v1.0.1", Releases.tagFrom("""{"tag_name":"v1.0.1","name":"AkashTV v1.0.1","assets":[]}"""))
        assertNull(Releases.tagFrom("""{"message":"Not Found"}"""))
        assertNull(Releases.tagFrom("not json"))
    }
}
