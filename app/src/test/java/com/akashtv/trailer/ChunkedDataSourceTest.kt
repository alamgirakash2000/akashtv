package com.akashtv.trailer

import android.app.Application
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ChunkedDataSourceTest {

    /** Serves a byte array like a server that honours Range and answers 416 past the end. */
    private class FakeServer(val data: ByteArray, val refuseFirst403: Int = 0) : BaseDataSource(true) {
        val opened = ArrayList<Pair<Long, Long>>()
        private var refusals = refuseFirst403
        private var uri: Uri? = null
        private var pos = 0
        private var left = 0L

        override fun open(dataSpec: DataSpec): Long {
            if (refusals > 0) {
                refusals--
                throw HttpDataSource.InvalidResponseCodeException(403, "Forbidden", null, emptyMap(), dataSpec, ByteArray(0))
            }
            if (dataSpec.position >= data.size) {
                throw HttpDataSource.InvalidResponseCodeException(416, "Range Not Satisfiable", null, emptyMap(), dataSpec, ByteArray(0))
            }
            uri = dataSpec.uri
            opened += dataSpec.position to dataSpec.length
            pos = dataSpec.position.toInt()
            val avail = data.size - pos.toLong()
            left = if (dataSpec.length == C.LENGTH_UNSET.toLong()) avail else minOf(avail, dataSpec.length)
            return left
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (left == 0L) return C.RESULT_END_OF_INPUT
            val n = minOf(length.toLong(), left, 7777L).toInt()
            System.arraycopy(data, pos, buffer, offset, n)
            pos += n
            left -= n
            return n
        }

        override fun getUri(): Uri? = uri
        override fun close() { uri = null }
    }

    private val data = ByteArray(5 * 1024 * 1024 + 123) { (it * 31 % 251).toByte() }

    private fun readAll(source: ChunkedDataSource, spec: DataSpec): Pair<Long, ByteArray> {
        val length = source.open(spec)
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = source.read(buf, 0, buf.size)
            if (n == C.RESULT_END_OF_INPUT) break
            out.write(buf, 0, n)
        }
        source.close()
        return length to out.toByteArray()
    }

    @Test
    fun youtubeFileIsReadInBoundedRanges() {
        val server = FakeServer(data)
        val source = ChunkedDataSource(server, chunkBytes = 2L * 1024 * 1024)
        val uri = Uri.parse("https://rr1---sn-abc.googlevideo.com/videoplayback?itag=136&clen=${data.size}")
        val (length, bytes) = readAll(source, DataSpec(uri))
        assertEquals(data.size.toLong(), length)
        assertArrayEquals(data, bytes)
        assertEquals(listOf(0L to 2097152L, 2097152L to 2097152L, 4194304L to (data.size - 4194304L)), server.opened)
    }

    @Test
    fun seekInsideFileStartsThereAndStaysBounded() {
        val server = FakeServer(data)
        val source = ChunkedDataSource(server, chunkBytes = 2L * 1024 * 1024)
        val uri = Uri.parse("https://rr1---sn-abc.googlevideo.com/videoplayback?clen=${data.size}")
        val start = 3_000_000L
        val (length, bytes) = readAll(source, DataSpec.Builder().setUri(uri).setPosition(start).build())
        assertEquals(data.size - start, length)
        assertArrayEquals(data.copyOfRange(start.toInt(), data.size), bytes)
        server.opened.forEach { (_, len) -> assertEquals(true, len in 1..2097152) }
    }

    @Test
    fun unknownLengthEndsOn416() {
        val server = FakeServer(data)
        val source = ChunkedDataSource(server, chunkBytes = 1L * 1024 * 1024)
        val uri = Uri.parse("https://rr1---sn-abc.googlevideo.com/videoplayback?itag=136")
        val (length, bytes) = readAll(source, DataSpec(uri))
        assertEquals(C.LENGTH_UNSET.toLong(), length)
        assertArrayEquals(data, bytes)
    }

    @Test
    fun oneRefusedRangeIsAskedAgain() {
        val server = FakeServer(data, refuseFirst403 = 1)
        val source = ChunkedDataSource(server)
        val uri = Uri.parse("https://rr1---sn-abc.googlevideo.com/videoplayback?clen=${data.size}")
        val (_, bytes) = readAll(source, DataSpec(uri))
        assertArrayEquals(data, bytes)
    }

    @Test
    fun otherHostsPassStraightThrough() {
        val server = FakeServer(data)
        val source = ChunkedDataSource(server)
        val (length, bytes) = readAll(source, DataSpec(Uri.parse("https://image.example.com/file.mp4")))
        assertEquals(data.size.toLong(), length)
        assertArrayEquals(data, bytes)
        assertEquals(listOf(0L to C.LENGTH_UNSET.toLong()), server.opened)
    }
}
