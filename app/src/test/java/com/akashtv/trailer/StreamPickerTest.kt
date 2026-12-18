package com.akashtv.trailer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamPickerTest {

    private fun v(h: Int, codec: String, container: String = "mp4", fps: Int = 30, kbps: Int = h * 2, kind: StreamKind = StreamKind.VIDEO_ONLY, delivery: Delivery = Delivery.PROGRESSIVE) =
        StreamOption("https://v.example/$kind/$codec/$h/$fps", kind, container, codec, h * 16 / 9, h, fps, kbps * 1000, delivery)

    private fun a(kbps: Int, codec: String, container: String, original: Boolean = true) =
        StreamOption("https://a.example/$codec/$kbps/$original", StreamKind.AUDIO_ONLY, container, codec, bitrate = kbps * 1000, originalAudio = original)

    /** Roughly what YouTube returns for a normal 1080p trailer. */
    private val typical = listOf(
        v(144, "avc1.4d400c"), v(240, "avc1.4d4015"), v(360, "avc1.4d401e"), v(480, "avc1.4d401f"),
        v(720, "avc1.4d401f"), v(1080, "avc1.640028"),
        v(144, "vp9", "webm"), v(360, "vp9", "webm"), v(720, "vp9", "webm"), v(1080, "vp9", "webm"),
        v(720, "av01.0.05M.08"), v(1080, "av01.0.08M.08"),
        v(360, "avc1.42001E, mp4a.40.2", kind = StreamKind.MUXED),
        a(48, "mp4a.40.5", "m4a"), a(128, "mp4a.40.2", "m4a"), a(130, "opus", "webm"), a(60, "opus", "webm"),
    )

    @Test
    fun previewIsAvc720VideoOnly() {
        val p = StreamPicker.pickPreview(typical)!!
        assertEquals(StreamKind.VIDEO_ONLY, p.kind)
        assertEquals(720, p.height)
        assertTrue(p.codec!!.startsWith("avc1"))
    }

    @Test
    fun previewNeverAbove720() {
        val onlyBig = listOf(v(1080, "avc1.640028"), v(1440, "vp9", "webm"), v(2160, "vp9", "webm"))
        assertNull(StreamPicker.pickPreview(onlyBig))
    }

    @Test
    fun previewPrefersAvcOverVp9EvenWhenVp9IsTaller() {
        val list = listOf(v(480, "avc1.4d401f"), v(720, "vp9", "webm"))
        assertEquals("avc1.4d401f", StreamPicker.pickPreview(list)!!.codec)
    }

    @Test
    fun previewUsesVp9WhenNoAvc() {
        val list = listOf(v(720, "vp9", "webm"), v(480, "vp9", "webm"), v(720, "av01.0.05M.08"))
        val p = StreamPicker.pickPreview(list)!!
        assertEquals("vp9", p.codec)
        assertEquals(720, p.height)
    }

    @Test
    fun av1IsNeverPicked() {
        val list = listOf(v(720, "av01.0.05M.08"), v(480, "av01.0.04M.08"), a(128, "mp4a.40.2", "m4a"))
        val pick = StreamPicker.pick(list)
        assertNull(pick.preview)
        assertNull(pick.fullVideo)
        assertFalse(pick.hasPreview)
    }

    @Test
    fun previewPrefers30FpsAtSameHeight() {
        val list = listOf(v(720, "avc1.64001F", fps = 60), v(720, "avc1.4d401f", fps = 30))
        assertEquals(30, StreamPicker.pickPreview(list)!!.fps)
    }

    @Test
    fun previewFallsBackToMuxedFile() {
        val list = listOf(v(360, "avc1.42001E, mp4a.40.2", kind = StreamKind.MUXED), a(128, "mp4a.40.2", "m4a"))
        val p = StreamPicker.pickPreview(list)!!
        assertEquals(StreamKind.MUXED, p.kind)
    }

    @Test
    fun dashAndHlsEntriesAreSkipped() {
        val list = listOf(v(720, "avc1.4d401f", delivery = Delivery.DASH), v(480, "avc1.4d401f", delivery = Delivery.HLS), v(360, "avc1.4d401e"))
        assertEquals(360, StreamPicker.pickPreview(list)!!.height)
    }

    @Test
    fun fullMergesAvc1080WithBestM4a() {
        val (video, audio) = StreamPicker.pickFull(typical)!!
        assertEquals(1080, video.height)
        assertTrue(video.codec!!.startsWith("avc1"))
        assertEquals("m4a", audio!!.container)
        assertEquals(128_000, audio.bitrate)
    }

    @Test
    fun fullNeverAbove1080() {
        val list = typical + listOf(v(1440, "avc1.640032"), v(2160, "vp9", "webm"))
        assertEquals(1080, StreamPicker.pickFull(list)!!.first.height)
    }

    @Test
    fun fullAudioPrefersOriginalTrackOverDub() {
        val list = listOf(v(1080, "avc1.640028"), a(128, "mp4a.40.2", "m4a", original = false), a(96, "mp4a.40.2", "m4a", original = true))
        assertTrue(StreamPicker.pickFull(list)!!.second!!.originalAudio)
    }

    @Test
    fun fullAudioUsesOpusWhenNoM4a() {
        val list = listOf(v(1080, "avc1.640028"), a(130, "opus", "webm"))
        assertEquals("opus", StreamPicker.pickFull(list)!!.second!!.codec)
    }

    @Test
    fun fullFallsBackToMuxedWhenNoAudioOnly() {
        val list = listOf(v(1080, "avc1.640028"), v(360, "avc1.42001E, mp4a.40.2", kind = StreamKind.MUXED))
        val (video, audio) = StreamPicker.pickFull(list)!!
        assertEquals(StreamKind.MUXED, video.kind)
        assertNull(audio)
    }

    @Test
    fun nothingUsableGivesEmptyPick() {
        val pick = StreamPicker.pick(emptyList())
        assertNull(pick.preview)
        assertNull(pick.fullVideo)
        assertNull(pick.fullAudio)
        assertFalse(pick.hasPreview)
        assertFalse(pick.hasFull)
    }

    @Test
    fun hlsIsKeptAsLastResort() {
        val pick = StreamPicker.pick(emptyList(), "https://manifest.example/index.m3u8")
        assertTrue(pick.hasPreview)
        assertTrue(pick.hasFull)
    }

    @Test
    fun missingCodecFallsBackOnContainer() {
        val list = listOf(
            StreamOption("u1", StreamKind.VIDEO_ONLY, "webm", null, height = 720),
            StreamOption("u2", StreamKind.VIDEO_ONLY, "mp4", null, height = 480),
        )
        assertEquals("u2", StreamPicker.pickPreview(list)!!.url)
    }

    @Test
    fun heightAndFpsFromLabels() {
        assertEquals(720, StreamPicker.heightFromLabel("720p"))
        assertEquals(1080, StreamPicker.heightFromLabel("1080p60"))
        assertEquals(60, StreamPicker.fpsFromLabel("1080p60"))
        assertEquals(0, StreamPicker.fpsFromLabel("720p"))
        assertEquals(0, StreamPicker.heightFromLabel(null))
    }
}
