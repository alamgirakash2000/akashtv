package com.akashtv.trailer

/** How a stream is delivered. Only progressive files and HLS can be played here (no DASH module). */
enum class Delivery { PROGRESSIVE, HLS, DASH, OTHER }

enum class StreamKind { VIDEO_ONLY, MUXED, AUDIO_ONLY }

/**
 * One stream of a trailer, reduced to what the picker needs. Kept free of NewPipe types so the
 * picking rules can be tested with made up lists.
 */
data class StreamOption(
    val url: String,
    val kind: StreamKind,
    /** File type, for example "mp4", "webm" or "m4a". */
    val container: String,
    /** Codec string as YouTube gives it, for example "avc1.4d401f", "vp9", "av01.0.05M.08", "mp4a.40.2", "opus". */
    val codec: String?,
    val width: Int = 0,
    val height: Int = 0,
    val fps: Int = 0,
    val bitrate: Int = 0,
    val delivery: Delivery = Delivery.PROGRESSIVE,
    /** For audio: false for dubbed or described tracks, so the original language wins. */
    val originalAudio: Boolean = true,
) {
    override fun toString(): String =
        "$kind $container ${codec ?: "?"} ${width}x$height@$fps ${bitrate / 1000}kbps $delivery"
}

/** What to play for one trailer. A null part means that kind of playback is not possible. */
data class TrailerPick(
    /** Muted preview: one video stream, 720p or lower. */
    val preview: StreamOption?,
    /** Full screen video. When [fullAudio] is null this stream already carries sound. */
    val fullVideo: StreamOption?,
    val fullAudio: StreamOption?,
    /** Last resort when there are no progressive files at all. */
    val hlsUrl: String?,
) {
    val hasPreview get() = preview != null || hlsUrl != null
    val hasFull get() = fullVideo != null || hlsUrl != null
}

/**
 * Picks streams that the Fire TV Stick decodes well. AVC in mp4 comes first, then VP9. AV1 is never
 * picked because the stick has to decode it in software. Only progressive files are used, since the
 * app has no DASH module and progressive files start fastest anyway.
 */
object StreamPicker {
    const val PREVIEW_MAX_HEIGHT = 720
    const val FULL_MAX_HEIGHT = 1080

    fun pick(streams: List<StreamOption>, hlsUrl: String? = null): TrailerPick {
        val full = pickFull(streams)
        return TrailerPick(
            preview = pickPreview(streams),
            fullVideo = full?.first,
            fullAudio = full?.second,
            hlsUrl = hlsUrl?.takeIf { it.isNotBlank() },
        )
    }

    /** Lower is better. Null means the codec is not wanted at all. */
    internal fun videoCodecRank(s: StreamOption): Int? {
        val c = s.codec?.lowercase().orEmpty()
        return when {
            c.startsWith("avc") || c.startsWith("h264") -> 0
            c.startsWith("vp9") || c.startsWith("vp09") -> 1
            c.startsWith("av01") || c.startsWith("av1") -> null
            c.startsWith("hev") || c.startsWith("hvc") -> 2
            c.isEmpty() && s.container == "mp4" -> 0
            c.isEmpty() && s.container == "webm" -> 1
            c.isEmpty() -> 3
            else -> null
        }
    }

    private fun usableVideo(s: StreamOption, maxHeight: Int): Boolean =
        s.delivery == Delivery.PROGRESSIVE && s.url.isNotBlank() && s.height in 1..maxHeight && videoCodecRank(s) != null

    /** Best codec first, then the tallest picture, then 30 fps or less, then the lighter file. */
    private val videoOrder = compareBy<StreamOption>(
        { videoCodecRank(it) },
        { -it.height },
        { if (it.fps > 30) 1 else 0 },
        { it.bitrate },
    )

    fun pickPreview(streams: List<StreamOption>): StreamOption? {
        val videoOnly = streams.filter { it.kind == StreamKind.VIDEO_ONLY && usableVideo(it, PREVIEW_MAX_HEIGHT) }
        videoOnly.sortedWith(videoOrder).firstOrNull()?.let { return it }
        // A muxed file also works for the preview because the player turns its audio off.
        return streams.filter { it.kind == StreamKind.MUXED && usableVideo(it, PREVIEW_MAX_HEIGHT) }
            .sortedWith(videoOrder).firstOrNull()
    }

    /** Best audio for the full screen trailer: original language, then AAC in m4a, then the highest bitrate. */
    fun pickAudio(streams: List<StreamOption>): StreamOption? =
        streams.filter { it.kind == StreamKind.AUDIO_ONLY && it.delivery == Delivery.PROGRESSIVE && it.url.isNotBlank() }
            .filter { audioRank(it) != null }
            .sortedWith(compareBy({ if (it.originalAudio) 0 else 1 }, { audioRank(it) }, { -it.bitrate }))
            .firstOrNull()

    private fun audioRank(s: StreamOption): Int? {
        val c = s.codec?.lowercase().orEmpty()
        return when {
            c.startsWith("mp4a") || (c.isEmpty() && s.container == "m4a") -> 0
            c.startsWith("opus") || (c.isEmpty() && s.container == "webm") -> 1
            c.isEmpty() -> 2
            c.startsWith("ec-3") || c.startsWith("ac-3") -> 3
            else -> null
        }
    }

    /**
     * Full screen: a video only file up to 1080p merged with the best audio. When that is not possible,
     * the best muxed file is used on its own (second value null).
     */
    fun pickFull(streams: List<StreamOption>): Pair<StreamOption, StreamOption?>? {
        val video = streams.filter { it.kind == StreamKind.VIDEO_ONLY && usableVideo(it, FULL_MAX_HEIGHT) }
            .sortedWith(videoOrder).firstOrNull()
        val audio = pickAudio(streams)
        if (video != null && audio != null) return video to audio
        val muxed = streams.filter { it.kind == StreamKind.MUXED && usableVideo(it, FULL_MAX_HEIGHT) }
            .sortedWith(videoOrder).firstOrNull()
        return muxed?.let { it to null }
    }

    /** Reads the height out of labels like "720p", "1080p60" or "720p HDR" when the number itself is missing. */
    fun heightFromLabel(label: String?): Int =
        label?.let { Regex("""(\d{3,4})p""").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: 0

    fun fpsFromLabel(label: String?): Int =
        label?.let { Regex("""\d{3,4}p(\d{2,3})""").find(it)?.groupValues?.get(1)?.toIntOrNull() } ?: 0
}
