package com.akashtv.trailer

import android.app.Application
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Reads whole trailer files through the same data source stack the players use. Runs only with
 * -Plive=true. Results go to app/build/live/trailer_read.txt.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class TrailerReadLiveTest {
    private val live = System.getProperty("akashtv.live") == "true"
    private val out = File(File(System.getProperty("akashtv.root") ?: "."), "app/build/live").apply { mkdirs() }

    private class Read(val bytes: Long, val ms: Long, val firstMs: Long, val refreshes: Int, val refusedAt: List<Long>)

    /**
     * Reads the whole file. When YouTube refuses the url, it resolves the key again once and goes on
     * from the same byte, which is what the players do.
     */
    private fun readWhole(key: String, first: String, pick: (ResolvedTrailer) -> String): Read {
        var url = first
        var position = 0L
        var refreshes = 0
        var firstMs = -1L
        val refusedAt = ArrayList<Long>()
        val t0 = System.currentTimeMillis()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val source = PreviewPlayers.dataSource.createDataSource()
            try {
                source.open(DataSpec.Builder().setUri(Uri.parse(url)).setPosition(position).build())
                while (true) {
                    val n = source.read(buf, 0, buf.size)
                    if (n == C.RESULT_END_OF_INPUT) break
                    if (firstMs < 0) firstMs = System.currentTimeMillis() - t0
                    position += n
                }
                return Read(position, System.currentTimeMillis() - t0, firstMs, refreshes, refusedAt)
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                refusedAt += position
                if (refreshes >= 1) throw java.io.IOException("HTTP ${e.responseCode} at bytes $refusedAt", e)
                refreshes++
                url = pick(TrailerResolver.resolveNow(key))
            } finally {
                source.close()
            }
        }
    }

    @Test
    fun wholeFilesReadFast() {
        assumeTrue("live tests are off", live)
        val report = StringBuilder()
        var ok = 0
        try {
            for (key in listOf("uYPbbksJxIg", "zSWdZVtXT7E", "TcMBFSGVi1c", "Way9Dexny3w")) {
                val r = runCatching { TrailerResolver.resolveNow(key) }.getOrNull()
                if (r == null) {
                    report.appendLine("$key: resolve failed")
                    continue
                }
                val preview = r.pick.preview!!
                val clen = Uri.parse(preview.url).getQueryParameter("clen")
                val pv = runCatching { readWhole(key, preview.url) { it.pick.preview!!.url } }
                if (pv.isFailure) {
                    report.appendLine("$key preview read failed: ${pv.exceptionOrNull()}")
                    continue
                }
                val p = pv.getOrThrow()
                val mbps = p.bytes * 8.0 / 1000 / p.ms.coerceAtLeast(1)
                report.appendLine("$key preview ${preview.height}p: ${p.bytes} of $clen bytes in ${p.ms} ms (${"%.1f".format(mbps)} Mbps), first bytes after ${p.firstMs} ms, new urls ${p.refreshes} ${p.refusedAt}, trailer is ${r.durationSec} s long")
                assertTrue(p.bytes.toString() == clen)
                val full = r.pick.fullVideo!!
                val fv = runCatching { readWhole(key, full.url) { it.pick.fullVideo!!.url } }
                fv.onSuccess { report.appendLine("$key full ${full.height}p video: ${it.bytes} bytes in ${it.ms} ms (${"%.1f".format(it.bytes * 8.0 / 1000 / it.ms.coerceAtLeast(1))} Mbps), new urls ${it.refreshes} ${it.refusedAt}") }
                fv.onFailure { report.appendLine("$key full video read failed: $it") }
                if (mbps > 3.0) ok++
            }
        } finally {
            File(out, "trailer_read.txt").writeText(report.toString())
            println(report)
        }
        assertTrue("only $ok files read fast", ok >= 3)
    }
}
