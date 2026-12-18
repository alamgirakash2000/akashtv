package com.akashtv.player

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import com.akashtv.player.logic.TrackNames
import java.util.Locale

/** Collects what "Stats for nerds" shows. Decoder names and dropped frames only come through here. */
@OptIn(UnstableApi::class)
class PlaybackStats : AnalyticsListener {
    var videoDecoder: String? = null
        private set
    var audioDecoder: String? = null
        private set
    private var droppedFrames = 0L
    private var networkBps = 0L
    private var outputEncoding = C.ENCODING_INVALID
    private var outputRate = 0

    private var lastRendered = -1
    private var lastRenderedAt = 0L
    private var renderedFps = 0f

    /** Clears the numbers when a new item starts. */
    fun reset() {
        videoDecoder = null
        audioDecoder = null
        droppedFrames = 0
        outputEncoding = C.ENCODING_INVALID
        outputRate = 0
        lastRendered = -1
        renderedFps = 0f
    }

    override fun onVideoDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
        videoDecoder = decoderName
    }

    override fun onAudioDecoderInitialized(eventTime: AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
        audioDecoder = decoderName
    }

    override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
        this.droppedFrames += droppedFrames
    }

    override fun onBandwidthEstimate(eventTime: AnalyticsListener.EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
        networkBps = bitrateEstimate
    }

    override fun onAudioTrackInitialized(eventTime: AnalyticsListener.EventTime, audioTrackConfig: AudioSink.AudioTrackConfig) {
        outputEncoding = audioTrackConfig.encoding
        outputRate = audioTrackConfig.sampleRate
    }

    /** True when compressed audio goes straight to the TV or soundbar. */
    val isPassthrough: Boolean
        get() = outputEncoding != C.ENCODING_INVALID && !isPcm(outputEncoding)

    fun lines(player: ExoPlayer): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val v: Format? = player.videoFormat
        val a: Format? = player.audioFormat
        val counters = player.videoDecoderCounters
        val now = SystemClock.elapsedRealtime()
        if (counters != null) {
            counters.ensureUpdated()
            val rendered = counters.renderedOutputBufferCount
            if (lastRendered >= 0 && now > lastRenderedAt) {
                val fps = (rendered - lastRendered) * 1000f / (now - lastRenderedAt)
                if (fps >= 0) renderedFps = fps
            }
            lastRendered = rendered
            lastRenderedAt = now
        }

        if (v != null) {
            val fr = if (v.frameRate > 0) String.format(Locale.US, "%.3f fps", v.frameRate).replace(".000", "") else "fps unknown"
            out += "Resolution" to "${v.width} x ${v.height}"
            out += "Frame rate" to "$fr  (showing ${String.format(Locale.US, "%.1f", renderedFps)})"
            out += "Video codec" to listOfNotNull(TrackNames.videoCodecName(v.sampleMimeType), v.codecs).joinToString("  ")
            out += "Video decoder" to (videoDecoder ?: "starting")
        } else {
            out += "Video" to "none"
        }
        if (a != null) {
            val rate = if (a.sampleRate > 0) "${a.sampleRate / 1000.0} kHz".replace(".0 kHz", " kHz") else ""
            out += "Audio codec" to listOf(
                TrackNames.audioCodecName(a.sampleMimeType) ?: "?",
                TrackNames.channelLayout(a.channelCount),
                rate,
            ).filter { it.isNotEmpty() }.joinToString("  ")
            out += "Audio decoder" to when {
                isPassthrough -> "passthrough to TV or soundbar"
                else -> audioDecoder ?: "starting"
            }
            out += "Audio output" to outputName()
        }
        val bitrate = v?.let { f -> listOf(f.bitrate, f.averageBitrate, f.peakBitrate).firstOrNull { it > 0 } }
        out += "Bitrate" to listOfNotNull(
            bitrate?.let { "video ${mbps(it.toLong())}" },
            if (networkBps > 0) "network ${mbps(networkBps)}" else null,
        ).ifEmpty { listOf("measuring") }.joinToString("  ")
        val buffer = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0)
        out += "Buffer" to String.format(Locale.US, "%.1f s", buffer / 1000.0)
        out += "Dropped frames" to droppedFrames.toString()
        return out
    }

    private fun outputName(): String = when (outputEncoding) {
        C.ENCODING_INVALID -> "starting"
        C.ENCODING_PCM_16BIT -> "PCM 16 bit"
        C.ENCODING_PCM_FLOAT -> "PCM float"
        C.ENCODING_AC3 -> "Dolby Digital bitstream"
        C.ENCODING_E_AC3, C.ENCODING_E_AC3_JOC -> "Dolby Digital Plus bitstream"
        C.ENCODING_DTS, C.ENCODING_DTS_HD -> "DTS bitstream"
        C.ENCODING_DOLBY_TRUEHD -> "TrueHD bitstream"
        else -> "encoding $outputEncoding"
    } + if (outputRate > 0) "  ${outputRate / 1000} kHz" else ""

    private fun isPcm(encoding: Int) = encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT ||
        encoding == C.ENCODING_PCM_8BIT || encoding == C.ENCODING_PCM_24BIT || encoding == C.ENCODING_PCM_32BIT ||
        encoding == C.ENCODING_PCM_16BIT_BIG_ENDIAN || encoding == C.ENCODING_PCM_24BIT_BIG_ENDIAN ||
        encoding == C.ENCODING_PCM_32BIT_BIG_ENDIAN

    private fun mbps(bps: Long) = String.format(Locale.US, "%.1f Mbps", bps / 1_000_000.0)
}
