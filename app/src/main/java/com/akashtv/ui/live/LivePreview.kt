package com.akashtv.ui.live

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import com.akashtv.data.PlayRequests
import com.akashtv.data.db.ChannelEntity
import com.akashtv.graph
import com.akashtv.player.PlayerEngine
import com.akashtv.trailer.Trailers
import com.akashtv.ui.common.Play
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

private const val TAG = "AkashLivePreview"

/**
 * Its own client for the preview. The shared one keeps a disk cache and ends every call after
 * five minutes, both wrong for a stream that never ends.
 */
private val mainHandler = Handler(Looper.getMainLooper())

private val previewHttp: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
}

/** A small muted player for the Live TV preview. Video only, low buffer. */
@OptIn(UnstableApi::class)
private fun previewPlayer(context: Context, http: OkHttpClient): ExoPlayer {
    val extractors = DefaultExtractorsFactory().setTsExtractorFlags(
        DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS,
    )
    val source = DefaultMediaSourceFactory(DefaultDataSource.Factory(context, OkHttpDataSource.Factory(http).setUserAgent(PlayerEngine.USER_AGENT)), extractors)
    val load = DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 10_000, 800, 1_500).build()
    return ExoPlayer.Builder(context)
        .setMediaSourceFactory(source)
        .setLoadControl(load)
        .build()
        .apply {
            volume = 0f
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
                .setMaxVideoSize(1280, 720)
                .build()
        }
}

/**
 * Plays the focused channel small and muted after [delayMs], only while no other stream is
 * open. The provider allows one connection, so it stops the moment the player opens, the
 * screen goes away or the app leaves the foreground.
 */
@Composable
fun LivePreview(channel: ChannelEntity?, modifier: Modifier = Modifier, delayMs: Long = 1200, onShowing: (Boolean) -> Unit = {}) {
    val context = LocalContext.current
    val graph = context.graph
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var showing by remember { mutableStateOf(false) }
    var resumed by remember { mutableStateOf(true) }

    fun release() {
        player?.let {
            it.stop()
            it.release()
        }
        player = null
        showing = false
        onShowing(false)
        Play.stopLivePreview = null
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE -> { resumed = false; release() }
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose {
            lifecycle.removeObserver(obs)
            release()
        }
    }

    LaunchedEffect(channel?.streamId, resumed) {
        release()
        if (channel == null || !resumed) return@LaunchedEffect
        delay(delayMs)
        if (Play.playerOpen) {
            Log.i(TAG, "skipped, the player is open")
            return@LaunchedEffect
        }
        val url = runCatching { graph.playback.streamUrl(PlayRequests.live(channel)) }
            .onFailure { Log.w(TAG, "no address for ${channel.streamId}: ${it.javaClass.simpleName}") }
            .getOrNull() ?: return@LaunchedEffect
        // The player may have opened while the address was being built.
        if (Play.playerOpen) return@LaunchedEffect
        val started = System.currentTimeMillis()
        Log.i(TAG, "start ${channel.streamId}")
        Trailers.stopPreviews()
        val p = previewPlayer(context, previewHttp)
        var retries = 0
        // Live streams sometimes close early. Reconnect a few times, like the full player does.
        fun reconnect() {
            if (retries >= 3) return
            retries++
            Log.i(TAG, "reconnect $retries for ${channel.streamId}")
            mainHandler.postDelayed({
                if (player === p) {
                    p.seekToDefaultPosition()
                    p.prepare()
                }
            }, 1000L)
        }
        p.addListener(object : Player.Listener {
            override fun onRenderedFirstFrame() {
                Log.i(TAG, "first frame for ${channel.streamId} after ${System.currentTimeMillis() - started} ms")
                showing = true
                onShowing(true)
            }

            override fun onPlaybackStateChanged(state: Int) {
                Log.i(TAG, "state $state after ${System.currentTimeMillis() - started} ms")
                if (state == Player.STATE_ENDED) reconnect()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                Log.w(TAG, "preview failed: ${error.errorCodeName}")
                showing = false
                onShowing(false)
                reconnect()
            }
        })
        p.setMediaItem(MediaItem.fromUri(url))
        p.playWhenReady = true
        p.prepare()
        player = p
        Play.stopLivePreview = { release() }
    }

    Box(modifier.background(androidx.compose.ui.graphics.Color.Black)) {
        val current = player
        if (current != null) {
            AndroidView(
                factory = { SurfaceView(it) },
                update = { current.setVideoSurfaceView(it) },
                onRelease = { current.clearVideoSurface() },
                modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (showing) 1f else 0f },
            )
        }
    }
}
