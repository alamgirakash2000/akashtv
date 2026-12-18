package com.akashtv.trailer

import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.akashtv.ui.theme.familyFor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Full screen trailer with sound. OK pauses, Left and Right jump 10 seconds, Back closes it. */
@OptIn(UnstableApi::class)
class TrailerActivity : ComponentActivity() {
    companion object {
        const val EXTRA_KEY = "trailer_key"
        const val EXTRA_TITLE = "trailer_title"
        private val Accent = Color(0xFF38BDF8)

        /** Time to first frame of the last full screen trailer, for the debug screen. */
        @Volatile var lastFirstFrameMs: Long = -1
    }

    private var player by mutableStateOf<ExoPlayer?>(null)
    private var loading by mutableStateOf(true)
    private var paused by mutableStateOf(false)
    private var message by mutableStateOf<String?>(null)
    private var overlayUntil by mutableLongStateOf(0L)
    private var positionMs by mutableLongStateOf(0L)
    private var durationMs by mutableLongStateOf(0L)
    private var job: Job? = null
    private var retried = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val title = intent.getStringExtra(EXTRA_TITLE).orEmpty()
        setContent { Screen(title) }
    }

    override fun onStart() {
        super.onStart()
        start()
    }

    override fun onStop() {
        super.onStop()
        stopPlayer()
        // A trailer is short. Leaving the app ends it instead of keeping a stream around.
        if (!isChangingConfigurations) finish()
    }

    private fun start() {
        val key = intent.getStringExtra(EXTRA_KEY)
        if (key.isNullOrBlank()) {
            finish()
            return
        }
        Trailers.stopPreviews()
        if (player != null || job?.isActive == true) return
        loading = true
        showOverlay(5_000)
        val t0 = SystemClock.elapsedRealtime()
        job = lifecycleScope.launch {
            val trailer = TrailerResolver.resolve(key)
            val source = trailer?.let { PreviewPlayers.fullSource(it) }
            if (trailer == null || source == null) {
                failAndClose()
                return@launch
            }
            val p = ExoPlayer.Builder(this@TrailerActivity, DefaultRenderersFactory(this@TrailerActivity).setEnableDecoderFallback(true))
                .setAudioAttributes(
                    AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                    true,
                )
                .setHandleAudioBecomingNoisy(true)
                .setSeekBackIncrementMs(10_000)
                .setSeekForwardIncrementMs(10_000)
                .build()
            p.addListener(object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    if (!loading) return
                    loading = false
                    lastFirstFrameMs = SystemClock.elapsedRealtime() - t0
                    TrailerResolver.log("full trailer first frame for $key after $lastFirstFrameMs ms: ${trailer.pick.fullVideo} + ${trailer.pick.fullAudio}")
                }
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    paused = !p.playWhenReady
                }
                override fun onPlaybackStateChanged(playbackState: Int) {
                    if (playbackState == Player.STATE_ENDED) finish()
                }
                override fun onPlayerError(error: PlaybackException) {
                    TrailerResolver.log("full trailer error for $key: ${error.errorCodeName}")
                    if (!retried && error.isNetworkError()) {
                        // YouTube sometimes refuses a url it just gave out. Try once more with new urls.
                        retried = true
                        lifecycleScope.launch {
                            TrailerResolver.invalidate(key)
                            val again = TrailerResolver.resolve(key)?.let { PreviewPlayers.fullSource(it) }
                            if (again == null || player !== p) {
                                if (player === p) failAndClose()
                                return@launch
                            }
                            p.setMediaSource(again, p.currentPosition)
                            p.prepare()
                        }
                        return
                    }
                    lifecycleScope.launch { failAndClose() }
                }
            })
            p.setMediaSource(source)
            p.playWhenReady = true
            p.prepare()
            player = p
        }
    }

    private suspend fun failAndClose() {
        player?.release()
        player = null
        loading = false
        message = "This trailer cannot be played right now."
        delay(2_500)
        finish()
    }

    private fun stopPlayer() {
        job?.cancel()
        job = null
        player?.release()
        player = null
    }

    private fun showOverlay(forMs: Long = 3_500) {
        overlayUntil = SystemClock.elapsedRealtime() + forMs
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val p = player
        val handled = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND,
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
            else -> false
        }
        if (!handled) return super.dispatchKeyEvent(event)
        if (event.action != KeyEvent.ACTION_DOWN || p == null) return true
        when (event.keyCode) {
            KeyEvent.KEYCODE_MEDIA_PLAY -> p.play()
            KeyEvent.KEYCODE_MEDIA_PAUSE -> p.pause()
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> p.seekBack()
            KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> p.seekForward()
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> Unit
            else -> if (event.repeatCount == 0) { if (p.playWhenReady) p.pause() else p.play() }
        }
        paused = !p.playWhenReady
        showOverlay()
        return true
    }

    @Composable
    private fun Screen(title: String) {
        val now by produceNow()
        val overlay = paused || now < overlayUntil || message != null
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(true)
                    }
                },
                update = { it.player = player },
                modifier = Modifier.fillMaxSize(),
            )
            if (loading && message == null) Spinner(Modifier.align(Alignment.Center).size(64.dp))

            LaunchedEffect(overlay) {
                while (overlay) {
                    player?.let {
                        positionMs = it.currentPosition.coerceAtLeast(0)
                        durationMs = it.duration.takeIf { d -> d > 0 } ?: durationMs
                    }
                    delay(250)
                }
            }

            AnimatedVisibility(
                visible = overlay,
                enter = fadeIn(tween(250)),
                exit = fadeOut(tween(400)),
                modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth(),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                        .padding(start = 64.dp, end = 64.dp, top = 96.dp, bottom = 40.dp),
                ) {
                    BasicText(
                        "TRAILER",
                        style = TextStyle(color = Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp, fontFamily = familyFor("A")),
                    )
                    Spacer(Modifier.height(6.dp))
                    BasicText(
                        message ?: title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = TextStyle(color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.Bold, fontFamily = familyFor(message ?: title)),
                    )
                    if (message == null && durationMs > 0) {
                        Spacer(Modifier.height(18.dp))
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            val fraction = (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                            Canvas(Modifier.weight(1f).height(6.dp)) {
                                val r = CornerRadius(size.height / 2, size.height / 2)
                                drawRoundRect(Color(0x40FFFFFF), cornerRadius = r)
                                drawRoundRect(Accent, size = Size(size.width * fraction, size.height), cornerRadius = r)
                            }
                            BasicText(
                                "${clock(positionMs)} / ${clock(durationMs)}",
                                style = TextStyle(color = Color(0xFFB9C0DA), fontSize = 18.sp, fontFamily = familyFor("0")),
                                modifier = Modifier.width(150.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    /** A clock that ticks while the screen is up, used to hide the overlay after a few seconds. */
    @Composable
    private fun produceNow() = androidx.compose.runtime.produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            delay(250)
            value = SystemClock.elapsedRealtime()
        }
    }

    @Composable
    private fun Spinner(modifier: Modifier) {
        val turn by rememberInfiniteTransition(label = "spin").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing)),
            label = "angle",
        )
        Canvas(modifier) {
            drawArc(Color(0x33FFFFFF), 0f, 360f, false, style = Stroke(5.dp.toPx()))
            drawArc(Accent, turn, 90f, false, style = Stroke(5.dp.toPx(), cap = StrokeCap.Round))
        }
    }

    private fun clock(ms: Long): String {
        val s = ms / 1000
        return "%d:%02d".format(s / 60, s % 60)
    }
}
