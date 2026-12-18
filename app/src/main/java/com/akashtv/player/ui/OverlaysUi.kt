package com.akashtv.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.akashtv.player.PlayerController
import com.akashtv.player.logic.TimeText
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.familyFor

/** Centre spinner while the stream loads. */
@Composable
internal fun Buffering(c: PlayerController) {
    val show = c.buffering && c.error == null && c.resumeAsk == null && !c.pauseScreen && c.scrub == null
    AnimatedVisibility(show, enter = fadeIn(tween(400, delayMillis = 250)), exit = fadeOut(tween(PlayerLook.FAST))) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Spinner(64.dp, stroke = 5.dp)
        }
    }
}

/** Paused for 10 s: dim the picture and show what is playing, Netflix style. */
@Composable
internal fun PauseScreen(c: PlayerController) {
    val r = c.request
    AnimatedVisibility(c.pauseScreen, enter = fadeIn(tween(600)), exit = fadeOut(tween(PlayerLook.MEDIUM))) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .background(PlayerLook.LeftScrim),
        ) {
            Column(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 76.dp)
                    .width(560.dp),
            ) {
                Text("You are watching", color = PlayerLook.Muted, fontSize = 20.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(10.dp))
                Text(
                    r.title,
                    color = Color.White,
                    fontSize = 46.sp,
                    lineHeight = 52.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = familyFor(r.title),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                episodeLine(r)?.let {
                    Spacer(Modifier.height(10.dp))
                    Text(it, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, fontFamily = familyFor(it), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                r.overview?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(16.dp))
                    Text(it, color = Color(0xFFD7DBEA), fontSize = 19.sp, lineHeight = 28.sp, fontFamily = familyFor(it), maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = PlayerLook.PadH, bottom = 40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Pause, null, tint = PlayerLook.Muted, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(8.dp))
                Text("Paused", color = PlayerLook.Muted, fontSize = 20.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

/** "Resume from 1:02:33" or "Start from beginning". */
@Composable
internal fun ResumeDialog(c: PlayerController) {
    val ask = c.resumeAsk
    val last = rememberLast(ask)
    AnimatedVisibility(ask != null, enter = fadeIn(tween(PlayerLook.MEDIUM)), exit = fadeOut(tween(PlayerLook.MEDIUM))) {
        val a = ask ?: last ?: return@AnimatedVisibility
        val r = c.request
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0xB3000000))
                .background(PlayerLook.LeftScrim),
        ) {
            Column(
                Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 76.dp)
                    .width(520.dp),
            ) {
                Text(
                    r.title,
                    color = Color.White,
                    fontSize = 40.sp,
                    lineHeight = 46.sp,
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = familyFor(r.title),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                episodeLine(r)?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, color = PlayerLook.Muted, fontSize = 21.sp, fontFamily = familyFor(it), maxLines = 1)
                }
                Spacer(Modifier.height(30.dp))
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    PillButton("Resume from ${TimeText.clock(a.resumeAtMs)}", Icons.Rounded.PlayArrow, a.focus == 0)
                    PillButton("Start from beginning", Icons.Rounded.Replay, a.focus == 1)
                }
            }
        }
    }
}

/** Last 30 s of an episode: next episode with a countdown. */
@Composable
internal fun NextEpisodeCard(c: PlayerController) {
    val card = c.nextCard
    val last = rememberLast(card)
    AnimatedVisibility(
        card != null,
        enter = slideInHorizontally(tween(PlayerLook.MEDIUM)) { it / 2 } + fadeIn(tween(PlayerLook.MEDIUM)),
        exit = slideOutHorizontally(tween(PlayerLook.FAST)) { it / 2 } + fadeOut(tween(PlayerLook.FAST)),
    ) {
        val k = card ?: last ?: return@AnimatedVisibility
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .fillMaxWidth(0.55f)
                    .height(260.dp)
                    .background(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color(0xCC000000))),
            )
            Column(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = PlayerLook.PadH, bottom = 46.dp)
                    .width(420.dp),
                horizontalAlignment = Alignment.End,
            ) {
                Text("Next episode", color = PlayerLook.Muted, fontSize = 18.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(4.dp))
                val line = episodeLine(k.next) ?: k.next.title
                Text(line, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold, fontFamily = familyFor(line), maxLines = 2, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(18.dp))
                val total = 10f
                val progress by animateFloatAsState(
                    if (k.countdown) (total - k.secondsLeft + 1) / total else 0f,
                    tween(1_000), label = "countdown",
                )
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    PillButton(
                        if (k.countdown) "Play now  ${k.secondsLeft}" else "Play now",
                        Icons.Rounded.PlayArrow,
                        focused = k.focus == 0,
                        progress = progress,
                    )
                    PillButton("Cancel", Icons.Rounded.Close, focused = k.focus == 1)
                }
            }
        }
    }
}

/** Live mode banner: LIVE badge, channel number and name, now and next. */
@Composable
internal fun LiveBanner(c: PlayerController) {
    AnimatedVisibility(
        c.bannerVisible && c.panel == null,
        enter = fadeIn(tween(PlayerLook.MEDIUM)) + slideInVertically(tween(PlayerLook.MEDIUM)) { it / 4 },
        exit = fadeOut(tween(PlayerLook.MEDIUM)) + slideOutVertically(tween(PlayerLook.MEDIUM)) { it / 4 },
    ) {
        val idx = if (c.bannerIndex >= 0) c.bannerIndex else c.channelIndex
        val ch = c.channels.getOrNull(idx)
        val name = ch?.name ?: c.request.title
        val nn = ch?.let { c.guideData[it.streamId] }
        val switching = c.bannerIndex >= 0 && c.bannerIndex != c.channelIndex
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(260.dp)
                    .background(PlayerLook.BottomScrim),
            )
            Row(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = PlayerLook.PadH, end = PlayerLook.PadH, bottom = 40.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                Box(
                    Modifier
                        .widthIn(min = 84.dp)
                        .background(Color(0x33FFFFFF), RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(ch?.number?.toString() ?: "–", color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
                }
                Spacer(Modifier.width(22.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        LiveBadge()
                        Spacer(Modifier.width(12.dp))
                        Text(name, color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = familyFor(name), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (switching) {
                            Spacer(Modifier.width(14.dp))
                            Spinner(22.dp, stroke = 3.dp)
                        }
                    }
                    val now = nn?.now
                    Spacer(Modifier.height(10.dp))
                    if (now != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Now", color = AkashColors.Accent, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp))
                            Text(now.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = familyFor(now.title), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            Spacer(Modifier.width(14.dp))
                            Text("${TimeText.wallClock(now.startMs)} – ${TimeText.wallClock(now.endMs)}", color = PlayerLook.Muted, fontSize = 17.sp)
                        }
                        if (now.endMs > now.startMs) {
                            Spacer(Modifier.height(8.dp))
                            ProgressLine(
                                ((c.clockMs - now.startMs).toFloat() / (now.endMs - now.startMs)).coerceIn(0f, 1f),
                                modifier = Modifier.widthIn(max = 520.dp),
                            )
                        }
                    } else {
                        Text("No guide information", color = PlayerLook.Muted, fontSize = 18.sp)
                    }
                    nn?.next?.let { next ->
                        Spacer(Modifier.height(8.dp))
                        Row {
                            Text("Next", color = PlayerLook.Muted, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(56.dp))
                            Text("${TimeText.wallClock(next.startMs)}  ${next.title}", color = PlayerLook.Muted, fontSize = 18.sp, fontFamily = familyFor(next.title), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(TimeText.wallClock(c.clockMs), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    Text("OK  Guide    ▲▼  Channels", color = PlayerLook.Muted, fontSize = 15.sp)
                }
            }
        }
    }
}

/** Stats for nerds, top left, updated every second. */
@Composable
internal fun StatsOverlay(c: PlayerController) {
    AnimatedVisibility(c.statsVisible, enter = fadeIn(tween(PlayerLook.FAST)), exit = fadeOut(tween(PlayerLook.FAST))) {
        Box(Modifier.fillMaxSize()) {
            Column(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(start = 32.dp, top = 28.dp)
                    .background(Color(0xCC05070F), RoundedCornerShape(12.dp))
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Text("Stats for nerds", color = AkashColors.Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                c.statsLines.forEach { (k, v) ->
                    Row {
                        Text(k, color = PlayerLook.Muted, fontSize = 14.sp, modifier = Modifier.width(128.dp))
                        Text(v, color = Color.White, fontSize = 14.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Small "Reconnecting" pill at the top while the network is being retried. */
@Composable
internal fun ReconnectPill(c: PlayerController) {
    AnimatedVisibility(
        c.reconnecting && c.error == null,
        enter = fadeIn(tween(PlayerLook.MEDIUM)) + slideInVertically(tween(PlayerLook.MEDIUM)) { -it },
        exit = fadeOut(tween(PlayerLook.MEDIUM)) + slideOutVertically(tween(PlayerLook.MEDIUM)) { -it },
    ) {
        Box(Modifier.fillMaxSize().padding(top = 30.dp), contentAlignment = Alignment.TopCenter) {
            GlassPill {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spinner(20.dp, stroke = 3.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Reconnecting", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
internal fun ToastPill(c: PlayerController) {
    val t = c.toast
    val last = rememberLast(t)
    AnimatedVisibility(t != null, enter = fadeIn(tween(PlayerLook.FAST)), exit = fadeOut(tween(PlayerLook.MEDIUM))) {
        Box(Modifier.fillMaxSize().padding(bottom = 64.dp), contentAlignment = Alignment.BottomCenter) {
            GlassPill { Text(t ?: last ?: "", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Medium) }
        }
    }
}

@Composable
internal fun ErrorScreen(c: PlayerController) {
    val e = c.error ?: return
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xE6000000)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = AkashColors.Live, modifier = Modifier.size(64.dp))
            Spacer(Modifier.height(16.dp))
            Text(e, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            Text(c.request.title, color = PlayerLook.Muted, fontSize = 19.sp, fontFamily = familyFor(c.request.title))
            Spacer(Modifier.height(28.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PillButton("Try again", Icons.Rounded.Replay, focused = true)
            }
            Spacer(Modifier.height(14.dp))
            Text("Press Back to leave", color = PlayerLook.Muted, fontSize = 16.sp)
        }
    }
}
