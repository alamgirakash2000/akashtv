package com.akashtv.trailer

import java.io.File
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Resolves real trailers on YouTube and reads the first bytes of the picked files. Runs only with
 * -Plive=true. Results go to app/build/live/trailer_live.txt.
 */
class TrailerLiveTest {
    private val live = System.getProperty("akashtv.live") == "true"
    private val root = File(System.getProperty("akashtv.root") ?: ".")
    private val out = File(root, "app/build/live").apply { mkdirs() }

    private val keys = linkedMapOf(
        "zSWdZVtXT7E" to "Interstellar",
        "EXeTwQWrcwY" to "The Dark Knight",
        "YoHD9XEInc0" to "Inception",
        "TcMBFSGVi1c" to "Avengers: Endgame",
        "uYPbbksJxIg" to "Oppenheimer",
        // Keys the provider itself gives for titles in the library.
        "Way9Dexny3w" to "Dune: Part Two (catalog)",
        "Ht22r0L-KM4" to "The Vampire Diaries (catalog)",
        "AFPIMHBzGDs" to "BEEF (catalog)",
    )

    private class Probe(val code: Int, val bytes: Int, val ms: Long, val head: ByteArray)

    /** Reads [length] bytes from the start of the file with a bounded range. */
    private fun probe(url: String, length: Int): Probe {
        val t0 = System.currentTimeMillis()
        val request = Request.Builder().url(url).header("Range", "bytes=0-${length - 1}")
        TrailerHttp.client.newCall(request.build()).execute().use { r ->
            val src = r.body.byteStream()
            val buf = ByteArray(64 * 1024)
            var total = 0
            val head = ByteArray(16)
            while (total < length) {
                val n = src.read(buf, 0, minOf(buf.size, length - total))
                if (n < 0) break
                if (total < 16) System.arraycopy(buf, 0, head, total, minOf(16 - total, n))
                total += n
            }
            return Probe(r.code, total, System.currentTimeMillis() - t0, head)
        }
    }

    private fun looksLikeMedia(head: ByteArray): Boolean {
        val mp4 = String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp"
        val webm = head[0] == 0x1A.toByte() && head[1] == 0x45.toByte() && head[2] == 0xDF.toByte() && head[3] == 0xA3.toByte()
        return mp4 || webm
    }

    /** Resolves one key and reads the first bytes of the picked files. False on a refused url. */
    private fun checkOne(key: String, name: String, report: StringBuilder, listStreams: Boolean): Boolean {
        val t = runCatching { TrailerResolver.resolveNow(key) }
        if (t.isFailure) {
            report.appendLine("   resolve failed: ${t.exceptionOrNull()}")
            return false
        }
        val r = t.getOrThrow()
        report.appendLine("   title: ${r.title}, ${r.durationSec} s, resolved in ${r.resolveMs} ms, ${r.streams.size} streams")
        if (listStreams) {
            r.streams.filter { it.kind != StreamKind.AUDIO_ONLY || it.originalAudio }
                .sortedWith(compareBy({ it.kind }, { -it.height }, { -it.bitrate }))
                .forEach { s -> report.appendLine("     - $s  client=${Regex("[?&]c=([A-Z_]+)").find(s.url)?.groupValues?.get(1)}") }
            val dubbed = r.streams.count { it.kind == StreamKind.AUDIO_ONLY && !it.originalAudio }
            if (dubbed > 0) report.appendLine("     (and $dubbed dubbed audio streams, never picked)")
        }
        report.appendLine("   preview pick: ${r.pick.preview}")
        report.appendLine("   full pick:    ${r.pick.fullVideo} + ${r.pick.fullAudio}")
        val preview = r.pick.preview
        assertNotNull("$name has no preview stream", preview)
        preview!!
        assertEquals("$name preview must be video only", StreamKind.VIDEO_ONLY, preview.kind)
        assertTrue("$name preview is ${preview.height}p", preview.height in 1..720)
        assertTrue("$name preview codec ${preview.codec}", preview.codec!!.startsWith("avc1"))
        val full = r.pick.fullVideo!!
        assertTrue(full.height <= 1080)
        assertTrue("$name full audio must be the original track", r.pick.fullAudio?.originalAudio ?: true)

        // First range of the preview, the same bounded 2 MB request the players make. Whole file
        // reads through the real data source are in TrailerReadLiveTest.
        val first = probe(preview.url, 2 * 1024 * 1024)
        val mbps = first.bytes * 8.0 / 1000.0 / first.ms.coerceAtLeast(1)
        report.appendLine("   preview first 2 MB: HTTP ${first.code}, ${first.bytes} bytes in ${first.ms} ms = ${"%.1f".format(mbps)} Mbps (stream peak ${"%.1f".format(preview.bitrate / 1e6)} Mbps), media=${looksLikeMedia(first.head)}")
        if (first.code !in 200..299) return false
        assertTrue("$name preview is not a media file", looksLikeMedia(first.head))
        assertTrue("$name got only ${first.bytes} bytes", first.bytes > 1024 * 1024)
        // Reading must clearly outpace playback, so the player never waits on the network.
        assertTrue("$name too slow: $mbps Mbps", mbps > 2 * preview.bitrate / 1e6)

        val fv = probe(full.url, 128 * 1024)
        report.appendLine("   full video first 128 KB: HTTP ${fv.code}, media=${looksLikeMedia(fv.head)}")
        if (fv.code !in 200..299) return false
        assertTrue(looksLikeMedia(fv.head))
        r.pick.fullAudio?.let { audio ->
            val fa = probe(audio.url, 128 * 1024)
            report.appendLine("   full audio first 128 KB: HTTP ${fa.code}, media=${looksLikeMedia(fa.head)}")
            if (fa.code !in 200..299) return false
            assertTrue(looksLikeMedia(fa.head))
        }
        return true
    }

    @Test
    fun resolvesRealTrailers() {
        assumeTrue("live tests are off", live)
        val report = StringBuilder()
        try {
            check(report)
        } finally {
            File(out, "trailer_live.txt").writeText(report.toString())
            println(report)
        }
    }

    private fun check(report: StringBuilder) {
        var ok = 0
        var retries = 0
        for ((key, name) in keys) {
            report.appendLine("== $name ($key)")
            // YouTube now and then refuses a url it just gave out (HTTP 403). The app then resolves
            // once more, so the test does the same and counts how often that was needed.
            var attempt = 1
            while (true) {
                val result = checkOne(key, name, report, listStreams = attempt == 1)
                if (result) { ok++; break }
                if (attempt == 2) break
                attempt++
                retries++
                report.appendLine("   attempt 2 with fresh urls")
            }
        }
        report.appendLine("== new urls were needed $retries times")

        // A key that does not exist must fail cleanly so the screen can fall back.
        val broken = runCatching { TrailerResolver.resolveNow("xxxxxxxxxx0") }
        report.appendLine("== broken key: ${if (broken.isFailure) "failed as expected: ${broken.exceptionOrNull()?.javaClass?.simpleName}" else "resolved?!"}")
        assertTrue(broken.isFailure)

        // The cache: a second resolve of the same key through the suspend path is instant.
        val firstKey = keys.keys.first()
        val warm = kotlinx.coroutines.runBlocking { TrailerResolver.resolve(firstKey) }
        val t0 = System.nanoTime()
        val again = kotlinx.coroutines.runBlocking { TrailerResolver.resolve(firstKey) }
        val cachedUs = (System.nanoTime() - t0) / 1000
        report.appendLine("== cache: second resolve of $firstKey took $cachedUs us, same answer=${warm === again}")
        assertTrue(warm === again)
        assertFalse(TrailerResolver.failedRecently(firstKey))

        report.appendLine("== resolved $ok of ${keys.size}")
        assertTrue("only $ok trailers resolved", ok >= 3)
    }
}
