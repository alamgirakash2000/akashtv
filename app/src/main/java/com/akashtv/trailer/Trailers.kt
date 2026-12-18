package com.akashtv.trailer

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class TrailerState { IDLE, LOADING, PLAYING, FALLBACK, ENDED }

/** Timings of the last preview, for the log and the debug screen. */
object TrailerStats {
    @Volatile var lastResolveMs: Long = -1
    @Volatile var lastFirstFrameMs: Long = -1
    @Volatile var lastPreview: String = ""
}

private const val PREFETCH_AFTER_MS = 1_000L
private const val FIRST_FRAME_TIMEOUT_MS = 12_000L
private const val FADE_IN_MS = 900
private const val FADE_OUT_MS = 700
private const val KEN_BURNS_MS = 16_000
private const val LETTERBOX_SAMPLES = 30
private const val LETTERBOX_EVERY_MS = 400L
/** The fade in waits this long at most for the bar check, so bars are cut before the video shows. */
private const val FADE_HOLD_MS = 1_500L

private sealed interface PreviewEvent {
    data object FirstFrame : PreviewEvent
    data object Ended : PreviewEvent
    data object Lost : PreviewEvent
    data object Timeout : PreviewEvent
    data class Failed(val error: PlaybackException) : PreviewEvent
}

/**
 * Background for the Home hero and the Details header. While [active] is false it shows the
 * backdrop still. When it turns true it plays the trailer muted (video only, 720p max) in a
 * second player and fades it in. When there is no trailer or extraction fails it pans and
 * zooms the backdrop slowly instead. Turning [active] off stops the trailer at once.
 */
@Composable
fun TrailerBackdrop(
    youtubeKey: String?,
    backdropUrl: String?,
    active: Boolean,
    modifier: Modifier = Modifier,
    onState: (TrailerState) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val key = youtubeKey?.trim()?.takeIf { it.isNotEmpty() }
    // The preview only runs while the screen is visible. Leaving the app or opening the player stops it.
    val run = active && lifecycleState.isAtLeast(Lifecycle.State.STARTED)

    var state by remember { mutableStateOf(TrailerState.IDLE) }
    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var textureView by remember { mutableStateOf<CropTextureView?>(null) }
    val videoAlpha = remember { Animatable(0f) }
    val kenBurns = remember { Animatable(0f) }
    val reportState by rememberUpdatedState(onState)

    LaunchedEffect(state) { reportState(state) }

    LaunchedEffect(key, run) {
        if (!run) {
            state = TrailerState.IDLE
            // Resolve early when a title stays in focus for a moment, so the trailer is ready on time.
            if (key != null) {
                delay(PREFETCH_AFTER_MS)
                TrailerResolver.prefetch(key)
            }
            return@LaunchedEffect
        }
        if (key == null || TrailerResolver.failedRecently(key)) {
            state = TrailerState.FALLBACK
            return@LaunchedEffect
        }
        state = TrailerState.LOADING
        val generation = PreviewPlayers.generation
        val t0 = SystemClock.elapsedRealtime()
        val trailer = TrailerResolver.resolve(key)
        val source = trailer?.let { PreviewPlayers.previewSource(it) }
        if (trailer == null || source == null) {
            state = TrailerState.FALLBACK
            return@LaunchedEffect
        }
        if (PreviewPlayers.generation != generation) {
            // Something asked all previews to stop while this one was still resolving.
            state = TrailerState.IDLE
            return@LaunchedEffect
        }
        val resolveMs = SystemClock.elapsedRealtime() - t0
        val events = Channel<PreviewEvent>(Channel.UNLIMITED)
        val p = PreviewPlayers.acquire(context) { events.trySend(PreviewEvent.Lost) }
        player = p
        var letterbox: Job? = null
        var fade: Job? = null
        try {
            p.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() { events.trySend(PreviewEvent.FirstFrame) }
                override fun onPlayerError(error: PlaybackException) { events.trySend(PreviewEvent.Failed(error)) }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) events.trySend(PreviewEvent.Ended)
                }
                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    textureView?.setVideoSize(videoSize.width, videoSize.height, videoSize.pixelWidthHeightRatio)
                }
            })
            p.setMediaSource(source)
            p.playWhenReady = true
            p.prepare()
            val view = snapshotFlow { textureView }.filterNotNull().first()
            p.videoSize.takeIf { it.width > 0 }?.let { view.setVideoSize(it.width, it.height, it.pixelWidthHeightRatio) }
            p.setVideoTextureView(view)

            var shown = false
            var retried = false
            var deadline = t0 + FIRST_FRAME_TIMEOUT_MS
            while (true) {
                val left = deadline - SystemClock.elapsedRealtime()
                val event = if (shown) events.receive()
                else withTimeoutOrNull(left.coerceAtLeast(1)) { events.receive() } ?: PreviewEvent.Timeout
                when (event) {
                    PreviewEvent.FirstFrame -> if (!shown) {
                        shown = true
                        state = TrailerState.PLAYING
                        val total = SystemClock.elapsedRealtime() - t0
                        TrailerStats.lastResolveMs = resolveMs
                        TrailerStats.lastFirstFrameMs = total
                        TrailerStats.lastPreview = trailer.pick.preview?.toString() ?: "hls"
                        TrailerResolver.log("preview first frame for $key after $total ms (resolve $resolveMs ms, player ${total - resolveMs} ms)")
                        val checked = CompletableDeferred<Unit>()
                        letterbox = launch { cutBars(view, key) { checked.complete(Unit) } }
                        fade = launch {
                            withTimeoutOrNull(FADE_HOLD_MS) { checked.await() }
                            videoAlpha.animateTo(1f, tween(FADE_IN_MS, easing = LinearOutSlowInEasing))
                        }
                    }
                    PreviewEvent.Ended -> {
                        letterbox?.cancel()
                        fade?.cancel()
                        state = TrailerState.ENDED
                        videoAlpha.animateTo(0f, tween(FADE_OUT_MS))
                        break
                    }
                    PreviewEvent.Lost -> {
                        state = TrailerState.IDLE
                        break
                    }
                    is PreviewEvent.Failed if !retried && event.error.isNetworkError() -> {
                        // YouTube sometimes refuses a url it just gave out. New urls usually work.
                        retried = true
                        TrailerResolver.log("preview for $key got ${event.error.errorCodeName}, resolving again")
                        TrailerResolver.invalidate(key)
                        val again = TrailerResolver.resolve(key)?.let { PreviewPlayers.previewSource(it) }
                        if (again == null) {
                            state = TrailerState.FALLBACK
                            break
                        }
                        p.setMediaSource(again, if (shown) p.currentPosition else 0L)
                        p.prepare()
                        deadline = SystemClock.elapsedRealtime() + FIRST_FRAME_TIMEOUT_MS
                    }
                    PreviewEvent.Timeout, is PreviewEvent.Failed -> {
                        TrailerResolver.log("preview for $key gave up: ${(event as? PreviewEvent.Failed)?.error?.errorCodeName ?: "no first frame in time"}")
                        state = TrailerState.FALLBACK
                        break
                    }
                }
            }
        } finally {
            // Runs at once when active turns false, so the backdrop is back on the very next frame.
            letterbox?.cancel()
            fade?.cancel()
            withContext(NonCancellable) { videoAlpha.snapTo(0f) }
            PreviewPlayers.release(p)
            player = null
        }
    }

    // Slow pan and zoom when there is no trailer to show. It eases back when the hero goes idle.
    val panZoom = state == TrailerState.FALLBACK && run
    LaunchedEffect(panZoom) {
        if (panZoom) {
            kenBurns.animateTo(1f, infiniteRepeatable(tween(KEN_BURNS_MS, easing = EaseInOutSine), RepeatMode.Reverse))
        } else if (kenBurns.value != 0f) {
            kenBurns.animateTo(0f, tween(500))
        }
    }

    Box(modifier.fillMaxSize().clipToBounds()) {
        AsyncImage(
            model = backdropUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val t = kenBurns.value
                    val scale = 1f + 0.12f * t
                    scaleX = scale
                    scaleY = scale
                    translationX = -0.035f * size.width * t
                    translationY = -0.02f * size.height * t
                },
        )
        if (player != null) {
            AndroidView(
                factory = { CropTextureView(it).also { view -> textureView = view } },
                modifier = Modifier.fillMaxSize(),
                update = { it.alpha = videoAlpha.value },
                onRelease = { if (textureView === it) textureView = null },
            )
        }
    }
}

/**
 * Looks at frames during the first seconds of the preview and zooms past black bars burned into the
 * video, so a wide film fills the hero like the backdrop does. [onChecked] runs at the first answer,
 * which lets the fade in start with the bars already gone.
 */
private suspend fun cutBars(view: CropTextureView, key: String, onChecked: () -> Unit) {
    val finder = BarFinder()
    var shown = 1f
    var answered = false
    repeat(LETTERBOX_SAMPLES) { i ->
        if (i > 0) delay(LETTERBOX_EVERY_MS)
        finder.add(view.measureRows())
        val target = finder.target() ?: return@repeat
        if (target < 1f && kotlin.math.abs(target - shown) > 0.01f) {
            TrailerResolver.log("preview for $key has bars, picture is ${(target * 100).toInt()} percent of the frame height")
            view.showPicture(target)
            shown = target
        } else if (target == 1f && shown < 1f) {
            view.showPicture(1f)
            shown = 1f
        }
        if (!answered) {
            answered = true
            onChecked()
        }
        // No bars at all: nothing more to learn.
        if (target == 1f) return
    }
    if (!answered) TrailerResolver.log("preview for $key: bar check saw too little picture to decide")
}

/** Errors where fresh urls may help: refused or failed HTTP requests. */
internal fun PlaybackException.isNetworkError() = errorCode in 2000..2999

object Trailers {
    /** Opens the full screen trailer with sound. Returns false when there is nothing to play. */
    fun watch(context: Context, youtubeKey: String?, title: String): Boolean {
        val key = youtubeKey?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        if (TrailerResolver.failedRecently(key)) return false
        stopPreviews()
        val intent = Intent(context, TrailerActivity::class.java)
            .putExtra(TrailerActivity.EXTRA_KEY, key)
            .putExtra(TrailerActivity.EXTRA_TITLE, title)
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        return true
    }

    /** Stops any preview right away, for example before the main player opens a provider stream. */
    fun stopPreviews() = PreviewPlayers.stopAll()

    /** Starts resolving a trailer in the background, for example when a details page opens. */
    fun prefetch(youtubeKey: String?) {
        youtubeKey?.trim()?.takeIf { it.isNotEmpty() }?.let { TrailerResolver.prefetch(it) }
    }
}
