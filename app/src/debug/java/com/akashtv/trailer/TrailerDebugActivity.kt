package com.akashtv.trailer

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import com.akashtv.ui.theme.familyFor
import kotlinx.coroutines.delay

/**
 * Debug only. A hero like screen to check the trailer preview by hand or from adb.
 *
 *   am start -n com.akashtv/com.akashtv.trailer.TrailerDebugActivity --es key zSWdZVtXT7E --es backdrop https://... --ez active true
 *
 * Extras: key ("none" for no key), backdrop, active, fail (force extraction failure), clear (drop the
 * cache), dual (two backdrops at once, to check that only one player is alive), stop (stopPreviews),
 * watch (full screen). OK on the remote toggles active.
 */
class TrailerDebugActivity : ComponentActivity() {
    private var key by mutableStateOf<String?>("zSWdZVtXT7E")
    private var backdrop by mutableStateOf<String?>("https://image.tmdb.org/t/p/w1280/xJHokMbljvjADYdit5fK5VQsXEG.jpg")
    private var active by mutableStateOf(false)
    private var dual by mutableStateOf(false)
    private var stateA by mutableStateOf(TrailerState.IDLE)
    private var stateB by mutableStateOf(TrailerState.IDLE)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        apply(intent)
        setContent { Screen() }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        apply(intent)
    }

    private fun apply(intent: Intent) {
        val x = intent.extras ?: return
        if (x.containsKey("fail")) TrailerResolver.forceFailure = x.getBoolean("fail")
        if (x.getBoolean("clear", false)) TrailerResolver.clear()
        if (x.containsKey("key")) key = x.getString("key")?.takeIf { it != "none" }
        if (x.containsKey("backdrop")) backdrop = x.getString("backdrop")?.takeIf { it != "none" }
        if (x.containsKey("dual")) dual = x.getBoolean("dual")
        if (x.containsKey("active")) switchActive(x.getBoolean("active"))
        if (x.getBoolean("stop", false)) {
            TrailerResolver.log("debug: stopPreviews at ${SystemClock.elapsedRealtime()}")
            Trailers.stopPreviews()
        }
        if (x.getBoolean("watch", false)) {
            val opened = Trailers.watch(this, key, "Interstellar")
            TrailerResolver.log("debug: watch returned $opened")
        }
    }

    private fun switchActive(value: Boolean) {
        TrailerResolver.log("debug: active=$value at ${SystemClock.elapsedRealtime()}")
        active = value
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || event.keyCode == KeyEvent.KEYCODE_ENTER) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) switchActive(!active)
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    @Composable
    private fun Screen() {
        val tick by produceState(0L) { while (true) { delay(200); value = SystemClock.elapsedRealtime() } }
        Box(Modifier.fillMaxSize().background(Color(0xFF0B1026))) {
            if (!dual) {
                TrailerBackdrop(key, backdrop, active, Modifier.fillMaxSize()) { s ->
                    TrailerResolver.log("debug: state A -> $s at ${SystemClock.elapsedRealtime()}")
                    stateA = s
                }
            } else {
                Row(Modifier.fillMaxSize()) {
                    TrailerBackdrop(key, backdrop, active, Modifier.weight(1f).fillMaxHeight()) { s ->
                        TrailerResolver.log("debug: state A -> $s")
                        stateA = s
                    }
                    TrailerBackdrop(key, backdrop, active, Modifier.weight(1f).fillMaxHeight()) { s ->
                        TrailerResolver.log("debug: state B -> $s")
                        stateB = s
                    }
                }
            }
            // Same kind of pre-darkened gradient the hero uses, so the screenshot looks like the real thing.
            Box(
                Modifier.fillMaxHeight().width(900.dp)
                    .background(Brush.horizontalGradient(listOf(Color(0xE60B1026), Color(0x990B1026), Color.Transparent))),
            )
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(0.35f)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xFF0B1026)))),
            )
            Column(
                Modifier.align(Alignment.TopStart).padding(start = 64.dp, top = 72.dp).width(720.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val font = familyFor("A")
                BasicText("Interstellar", style = TextStyle(color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.ExtraBold, fontFamily = font))
                BasicText("Trailer preview check (debug build)", style = TextStyle(color = Color(0xFF38BDF8), fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = font))
                // Reading the tick here redraws the numbers five times a second.
                if (tick < 0) return@Column
                val p = PreviewPlayers.current
                val audioGroups = p?.currentTracks?.groups?.count { it.type == C.TRACK_TYPE_AUDIO } ?: 0
                val lines = buildList {
                    add("key: ${key ?: "none"}   active: $active   forced failure: ${TrailerResolver.forceFailure}")
                    add("state: $stateA" + if (dual) "   second: $stateB" else "")
                    add("players: live ${PreviewPlayers.liveCount}, made ${PreviewPlayers.createdCount}, released ${PreviewPlayers.releasedCount}")
                    if (p != null) add("volume ${p.volume}, audio tracks in stream $audioGroups, video ${p.videoSize.width}x${p.videoSize.height}")
                    add("resolve ${TrailerStats.lastResolveMs} ms, first frame ${TrailerStats.lastFirstFrameMs} ms")
                    if (TrailerStats.lastPreview.isNotEmpty()) add("stream: ${TrailerStats.lastPreview}")
                }
                lines.forEach {
                    BasicText(it, style = TextStyle(color = Color(0xFFDDE3F5), fontSize = 18.sp, fontFamily = font))
                }
            }
        }
    }
}
