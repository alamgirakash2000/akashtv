package com.akashtv.trailer

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import java.util.concurrent.atomic.AtomicInteger

/**
 * Owns the one muted preview player. Asking for a new one releases the old one first, so there is
 * never more than one preview player alive. Main thread only, like ExoPlayer itself.
 */
@OptIn(UnstableApi::class)
internal object PreviewPlayers {
    private class Slot(val player: ExoPlayer, val onLost: () -> Unit)

    private var slot: Slot? = null
    private val created = AtomicInteger()
    private val released = AtomicInteger()

    /** Players made and released since the app started. Live count is the difference. */
    val createdCount get() = created.get()
    val releasedCount get() = released.get()
    val liveCount get() = created.get() - released.get()

    /** The preview player playing right now, if any. */
    val current: ExoPlayer? get() = slot?.player

    /** YouTube files are read in bounded ranges, see [ChunkedDataSource]. */
    val dataSource: DataSource.Factory by lazy { ChunkedDataSource.Factory(OkHttpDataSource.Factory(TrailerHttp.client)) }

    /** Gives a fresh preview player. Any older preview is released and its owner told through its onLost. */
    fun acquire(context: Context, onLost: () -> Unit): ExoPlayer {
        checkMain()
        slot?.let { old ->
            slot = null
            releasePlayer(old.player, "replaced")
            old.onLost()
        }
        // Small buffers: the preview should start fast and never hold much memory.
        val load = DefaultLoadControl.Builder()
            .setBufferDurationsMs(4_000, 15_000, 700, 1_500)
            .build()
        val player = ExoPlayer.Builder(context.applicationContext, DefaultRenderersFactory(context.applicationContext).setEnableDecoderFallback(true))
            .setLoadControl(load)
            .build()
        player.volume = 0f
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .setMaxVideoSize(1280, 720)
            .build()
        slot = Slot(player, onLost)
        created.incrementAndGet()
        TrailerResolver.log("preview player created, live=$liveCount")
        return player
    }

    /** Releases the player if it is still the current one. Safe to call twice. */
    fun release(player: ExoPlayer) {
        checkMain()
        val s = slot
        if (s != null && s.player === player) {
            slot = null
            releasePlayer(player, "released")
        }
    }

    private val stops = AtomicInteger()

    /** Goes up on every [stopAll], so a preview that is still resolving knows it must not start. */
    val generation get() = stops.get()

    /** Stops whatever preview is playing right now and tells its owner. */
    fun stopAll() {
        stops.incrementAndGet()
        if (Looper.myLooper() != Looper.getMainLooper()) {
            Handler(Looper.getMainLooper()).post { releaseCurrent() }
            return
        }
        releaseCurrent()
    }

    private fun releaseCurrent() {
        val s = slot ?: return
        slot = null
        releasePlayer(s.player, "stopped")
        s.onLost()
    }

    private fun releasePlayer(player: ExoPlayer, why: String) {
        player.stop()
        player.clearVideoSurface()
        player.release()
        released.incrementAndGet()
        TrailerResolver.log("preview player $why, live=$liveCount")
    }

    fun previewSource(trailer: ResolvedTrailer): MediaSource? {
        val p = trailer.pick
        p.preview?.let { return progressive(it.url) }
        return p.hlsUrl?.let { HlsMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(Uri.parse(it))) }
    }

    /** Full screen: separate video and audio files are played together with a merging source. */
    fun fullSource(trailer: ResolvedTrailer): MediaSource? {
        val p = trailer.pick
        val video = p.fullVideo
        if (video != null) {
            val audio = p.fullAudio ?: return progressive(video.url)
            return MergingMediaSource(true, true, progressive(video.url), progressive(audio.url))
        }
        return p.hlsUrl?.let { HlsMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(Uri.parse(it))) }
    }

    private fun progressive(url: String): MediaSource =
        ProgressiveMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(Uri.parse(url)))

    private fun checkMain() {
        check(Looper.myLooper() == Looper.getMainLooper()) { "preview players live on the main thread" }
    }
}
