package com.akashtv.trailer

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener

/**
 * Reads YouTube video files in fixed size ranges. The video servers pace an open ended request
 * (bytes=N-) down to about the speed of the video, sometimes slower, while a bounded range comes
 * back at full line speed. So every request here asks for at most [chunkBytes] and the next range is
 * opened when one runs out. Other hosts pass straight through.
 */
@OptIn(UnstableApi::class)
internal class ChunkedDataSource(
    private val upstream: DataSource,
    private val chunkBytes: Long = DEFAULT_CHUNK,
) : DataSource {

    companion object {
        const val DEFAULT_CHUNK = 2L * 1024 * 1024

        fun isYoutubeVideo(uri: Uri?): Boolean = uri?.host?.endsWith("googlevideo.com") == true

        /** The file size YouTube puts in the url as "clen", or null when it is missing. */
        fun contentLengthFromUrl(uri: Uri): Long? = runCatching { uri.getQueryParameter("clen")?.toLongOrNull() }.getOrNull()
    }

    class Factory(private val upstream: DataSource.Factory, private val chunkBytes: Long = DEFAULT_CHUNK) : DataSource.Factory {
        override fun createDataSource(): DataSource = ChunkedDataSource(upstream.createDataSource(), chunkBytes)
    }

    private var spec: DataSpec? = null
    private var chunked = false
    private var position = 0L
    /** Absolute end of what the player asked for, exclusive, or LENGTH_UNSET. */
    private var end = C.LENGTH_UNSET.toLong()
    /** Bytes left in the range that is open right now. */
    private var chunkLeft = 0L
    /** Request number, sent as "rn" like YouTube's own players do. */
    private var requests = 0

    override fun addTransferListener(transferListener: TransferListener) = upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        chunked = isYoutubeVideo(dataSpec.uri)
        if (!chunked) return upstream.open(dataSpec)
        position = dataSpec.position
        val fileLength = contentLengthFromUrl(dataSpec.uri)
        end = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.position + dataSpec.length
            fileLength != null -> fileLength
            else -> C.LENGTH_UNSET.toLong()
        }
        if (end != C.LENGTH_UNSET.toLong() && position >= end) {
            throw androidx.media3.datasource.DataSourceException(androidx.media3.common.PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE)
        }
        val opened = openChunk()
        return if (end != C.LENGTH_UNSET.toLong()) end - dataSpec.position else if (opened < chunkBytes) opened else C.LENGTH_UNSET.toLong()
    }

    /** Opens the next range at [position]. Returns how many bytes it holds. */
    private fun openChunk(): Long {
        val base = spec!!
        val want = if (end != C.LENGTH_UNSET.toLong()) minOf(chunkBytes, end - position) else chunkBytes
        requests++
        val uri = base.uri.buildUpon().appendQueryParameter("rn", requests.toString()).build()
        val next = base.buildUpon().setUri(uri).setPosition(position).setLength(want).build()
        val got = try {
            upstream.open(next)
        } catch (e: HttpDataSource.InvalidResponseCodeException) {
            upstream.close()
            if (e.responseCode == 416) return 0
            if (e.responseCode != 403) throw e
            // A refused range often works when asked again a moment later.
            Thread.sleep(300)
            upstream.open(next)
        }
        chunkLeft = if (got == C.LENGTH_UNSET.toLong()) want else minOf(got, want)
        return chunkLeft
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!chunked) return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        if (end != C.LENGTH_UNSET.toLong() && position >= end) return C.RESULT_END_OF_INPUT
        if (chunkLeft == 0L) {
            upstream.close()
            if (openChunk() == 0L) return C.RESULT_END_OF_INPUT
        }
        val n = upstream.read(buffer, offset, minOf(length.toLong(), chunkLeft).toInt())
        if (n == C.RESULT_END_OF_INPUT) {
            // The server sent less than asked for. Only an unknown length can end here.
            return if (end == C.LENGTH_UNSET.toLong()) C.RESULT_END_OF_INPUT
            else throw java.io.EOFException("range ended early at $position of $end")
        }
        position += n
        chunkLeft -= n
        return n
    }

    override fun getUri(): Uri? = if (chunked) spec?.uri else upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        spec = null
        chunkLeft = 0
        upstream.close()
    }
}
