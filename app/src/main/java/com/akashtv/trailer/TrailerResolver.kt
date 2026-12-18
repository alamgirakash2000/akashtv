package com.akashtv.trailer

import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.VideoStream

/** A trailer turned into playable urls. */
data class ResolvedTrailer(
    val key: String,
    val title: String,
    val durationSec: Long,
    val pick: TrailerPick,
    val streams: List<StreamOption>,
    val resolveMs: Long,
)

/**
 * Turns a YouTube key into direct stream urls with NewPipeExtractor. Work runs on the IO pool, the
 * same key is never resolved twice at once, and answers are kept in memory for a short time only
 * (the urls expire on YouTube's side after a few hours anyway).
 */
object TrailerResolver {
    private const val TAG = "AkashTrailer"
    private const val KEEP_MS = 30 * 60_000L
    private const val KEEP_FAILED_MS = 3 * 60_000L

    private class Entry(val trailer: ResolvedTrailer?, val at: Long, val error: String?)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val running = ConcurrentHashMap<String, Deferred<ResolvedTrailer?>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val permits = Semaphore(2)

    @Volatile private var ready = false

    /** Debug switch: when set, every resolve fails as if YouTube had refused the video. */
    @Volatile var forceFailure = false

    /** On the device the log goes to logcat, in JVM tests to the console. */
    private val onDevice = System.getProperty("java.vm.name")?.contains("Dalvik", ignoreCase = true) == true

    internal fun log(message: String) {
        if (onDevice) Log.i(TAG, message) else println("$TAG: $message")
    }

    @Synchronized
    fun init() {
        if (ready) return
        NewPipe.init(TrailerHttp.NewPipeDownloader(TrailerHttp.client), Localization("en", "US"), ContentCountry("US"))
        ready = true
    }

    /** A cached answer, or null when the key was never resolved or the answer is too old. */
    fun cached(key: String): ResolvedTrailer? = fresh(key)?.trailer

    /** True when the key failed a short time ago, so the caller can skip it right away. */
    fun failedRecently(key: String): Boolean = fresh(key)?.let { it.trailer == null } ?: false

    private fun fresh(key: String): Entry? {
        val e = cache[key] ?: return null
        val age = System.currentTimeMillis() - e.at
        val limit = if (e.trailer == null) KEEP_FAILED_MS else KEEP_MS
        if (age > limit) {
            cache.remove(key, e)
            return null
        }
        return e
    }

    /** Resolves the key, or returns null when there is nothing playable. Safe to call from the main thread. */
    suspend fun resolve(key: String): ResolvedTrailer? {
        if (!forceFailure) fresh(key)?.let { return it.trailer }
        return start(key).await()
    }

    /** Starts resolving in the background so the answer is ready when the preview starts. */
    fun prefetch(key: String) {
        if (fresh(key) == null) start(key)
    }

    private fun start(key: String): Deferred<ResolvedTrailer?> =
        running.computeIfAbsent(key) {
            scope.async {
                try {
                    permits.withPermit {
                        if (!forceFailure) fresh(key)?.let { return@withPermit it.trailer }
                        val t0 = System.currentTimeMillis()
                        val result = runCatching { resolveNow(key) }
                        val ms = System.currentTimeMillis() - t0
                        result.onSuccess { log("resolved $key in $ms ms: preview=${it.pick.preview} full=${it.pick.fullVideo} + ${it.pick.fullAudio}") }
                        result.onFailure { log("resolve failed for $key after $ms ms: ${it.javaClass.simpleName} ${it.message?.take(160)}") }
                        val trailer = result.getOrNull()?.takeIf { it.pick.hasPreview || it.pick.hasFull }
                        cache[key] = Entry(trailer, System.currentTimeMillis(), result.exceptionOrNull()?.message)
                        trailer
                    }
                } finally {
                    running.remove(key)
                }
            }
        }

    /** Blocking resolve that throws on failure. Used by [resolve] and by the JVM tests. */
    fun resolveNow(key: String): ResolvedTrailer {
        require(key.isNotBlank()) { "empty key" }
        if (forceFailure) throw IllegalStateException("forced failure")
        init()
        val t0 = System.currentTimeMillis()
        val extractor = ServiceList.YouTube.getStreamExtractor("https://www.youtube.com/watch?v=$key")
        extractor.fetchPage()
        val streams = ArrayList<StreamOption>()
        runCatching { extractor.videoOnlyStreams }.getOrDefault(emptyList()).forEach { v -> video(v, StreamKind.VIDEO_ONLY)?.let(streams::add) }
        runCatching { extractor.videoStreams }.getOrDefault(emptyList()).forEach { v -> video(v, StreamKind.MUXED)?.let(streams::add) }
        runCatching { extractor.audioStreams }.getOrDefault(emptyList()).forEach { a -> audio(a)?.let(streams::add) }
        val hls = runCatching { extractor.hlsUrl }.getOrNull()
        val pick = StreamPicker.pick(streams, hls)
        return ResolvedTrailer(
            key = key,
            title = runCatching { extractor.name }.getOrDefault(""),
            durationSec = runCatching { extractor.length }.getOrDefault(0L),
            pick = pick,
            streams = streams,
            resolveMs = System.currentTimeMillis() - t0,
        )
    }

    private fun delivery(m: DeliveryMethod?) = when (m) {
        DeliveryMethod.PROGRESSIVE_HTTP -> Delivery.PROGRESSIVE
        DeliveryMethod.HLS -> Delivery.HLS
        DeliveryMethod.DASH -> Delivery.DASH
        else -> Delivery.OTHER
    }

    private fun video(v: VideoStream, kind: StreamKind): StreamOption? {
        if (!v.isUrl) return null
        val label = v.getResolution()
        val height = v.height.takeIf { it > 0 } ?: StreamPicker.heightFromLabel(label)
        val fps = v.fps.takeIf { it > 0 } ?: StreamPicker.fpsFromLabel(label)
        return StreamOption(
            url = v.content,
            kind = kind,
            container = v.format?.suffix ?: "",
            codec = v.codec,
            width = v.width,
            height = height,
            fps = fps,
            bitrate = v.bitrate,
            delivery = delivery(v.deliveryMethod),
        )
    }

    private fun audio(a: AudioStream): StreamOption? {
        if (!a.isUrl) return null
        val type = runCatching { a.audioTrackType }.getOrNull()
        return StreamOption(
            url = a.content,
            kind = StreamKind.AUDIO_ONLY,
            container = a.format?.suffix ?: "",
            codec = a.codec,
            // bitrate is in bits per second, averageBitrate in kbps.
            bitrate = a.bitrate.takeIf { it > 0 } ?: (a.averageBitrate * 1000).coerceAtLeast(0),
            delivery = delivery(a.deliveryMethod),
            originalAudio = type == null || type == AudioTrackType.ORIGINAL,
        )
    }

    /** Forgets one key, for example after YouTube refused its urls, so the next resolve fetches new ones. */
    fun invalidate(key: String) {
        cache.remove(key)
    }

    /** Drops everything cached. Used by the debug screen to measure cold starts. */
    fun clear() = cache.clear()
}
