package com.akashtv.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.akashtv.player.ControlButton
import com.akashtv.player.ControlsRow
import com.akashtv.player.PlayRequest
import com.akashtv.player.PlayerController
import com.akashtv.player.logic.TimeText
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.familyFor
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

internal fun episodeLine(r: PlayRequest): String? {
    val parts = listOfNotNull(r.episodeLabel, r.episodeTitle?.takeIf { it.isNotBlank() })
    return if (parts.isEmpty()) null else parts.joinToString("  ·  ")
}

/** Title block at the top left, clock at the top right. Used by the controls and the info bar. */
@Composable
internal fun TopBar(c: PlayerController, showEnds: Boolean) {
    val r = c.request
    Box(
        Modifier
            .fillMaxWidth()
            .height(190.dp)
            .background(PlayerLook.TopScrim),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = PlayerLook.PadH, vertical = 30.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    r.title,
                    color = Color.White,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = familyFor(r.title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                episodeLine(r)?.let {
                    Spacer(Modifier.height(4.dp))
                    Text(it, color = PlayerLook.Muted, fontSize = 19.sp, fontFamily = familyFor(it), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (showEnds && c.durationMs > 0) {
                    Spacer(Modifier.height(8.dp))
                    val ends = TimeText.endsAt(c.clockMs, c.positionMs, c.durationMs, c.speed)
                    Text("Ends at ${TimeText.wallClock(ends)}", color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                }
            }
            Text(TimeText.wallClock(c.clockMs), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Up key: title, episode, "Ends at" and the clock. */
@Composable
internal fun InfoBar(c: PlayerController) {
    AnimatedVisibility(
        visible = c.infoVisible && !c.controlsVisible,
        enter = fadeIn(tween(PlayerLook.MEDIUM)) + slideInVertically(tween(PlayerLook.MEDIUM)) { -it / 3 },
        exit = fadeOut(tween(PlayerLook.FAST)) + slideOutVertically(tween(PlayerLook.FAST)) { -it / 3 },
    ) {
        TopBar(c, showEnds = true)
    }
}

/** OK key: top bar, timeline and the button row. */
@Composable
internal fun Controls(c: PlayerController) {
    AnimatedVisibility(
        visible = c.controlsVisible,
        enter = fadeIn(tween(PlayerLook.MEDIUM)),
        exit = fadeOut(tween(PlayerLook.MEDIUM)),
    ) {
        Box(Modifier.fillMaxSize()) {
            TopBar(c, showEnds = true)
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(250.dp)
                    .background(PlayerLook.BottomScrim),
            )
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = PlayerLook.PadH, end = PlayerLook.PadH, bottom = 34.dp),
            ) {
                Timeline(c)
                Spacer(Modifier.height(22.dp))
                ButtonRow(c)
            }
        }
    }
}

@Composable
private fun ButtonRow(c: PlayerController) {
    val buttons = c.controlButtons()
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        buttons.forEachIndexed { i, b ->
            val focused = c.controlsRow == ControlsRow.BUTTONS && c.buttonIndex == i
            val (label, icon) = when (b) {
                ControlButton.PLAY_PAUSE -> if (c.playing) "Pause" to Icons.Rounded.Pause else "Play" to Icons.Rounded.PlayArrow
                ControlButton.TRACKS -> b.label to Icons.Rounded.Subtitles
                ControlButton.NEXT -> b.label to Icons.Rounded.SkipNext
                ControlButton.SPEED -> (if (c.speed == 1f) "Speed" else "Speed ${com.akashtv.player.speedLabel(c.speed)}") to Icons.Rounded.Speed
                ControlButton.MORE -> b.label to Icons.Rounded.MoreHoriz
            }
            PillButton(label, icon, focused)
        }
    }
}

/** Played part, buffered part, current time and remaining time. Grows taller while scrubbing. */
@Composable
internal fun Timeline(c: PlayerController) {
    val dur = c.durationMs
    val scrub = c.scrub
    val shown = when {
        scrub != null -> scrub.targetMs
        c.pendingSeekMs != 0L -> (c.positionMs + c.pendingSeekMs).coerceIn(0, if (dur > 0) dur else Long.MAX_VALUE)
        else -> c.positionMs
    }
    val focused = c.controlsRow == ControlsRow.TIMELINE
    val barHeight by animateDpAsState(if (scrub != null) 14.dp else 6.dp, tween(PlayerLook.MEDIUM), label = "bar")
    val thumb by animateDpAsState(
        when {
            scrub != null -> 26.dp
            focused -> 20.dp
            else -> 0.dp
        },
        tween(PlayerLook.FAST), label = "thumb",
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            TimeText.clock(shown),
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.widthIn(min = 92.dp),
        )
        BoxWithConstraints(
            Modifier
                .weight(1f)
                .height(40.dp),
            contentAlignment = Alignment.BottomStart,
        ) {
            val widthPx = with(LocalDensity.current) { maxWidth.toPx() }
            val frac = if (dur > 0) (shown.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val buffered = if (dur > 0) (c.bufferedMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
            val startFrac = if (scrub != null && dur > 0) (scrub.startMs.toFloat() / dur).coerceIn(0f, 1f) else -1f
            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height(40.dp),
            ) {
                val h = barHeight.toPx()
                val y = size.height / 2 - h / 2
                val r = CornerRadius(h / 2, h / 2)
                drawRoundRect(Color(0x40FFFFFF), Offset(0f, y), Size(size.width, h), r)
                drawRoundRect(Color(0x73FFFFFF), Offset(0f, y), Size(size.width * buffered, h), r)
                drawRoundRect(AkashColors.Accent, Offset(0f, y), Size(size.width * frac, h), r)
                if (startFrac >= 0f) {
                    val x = size.width * startFrac
                    drawLine(Color.White, Offset(x, y - 6.dp.toPx()), Offset(x, y + h + 6.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
                }
                val t = thumb.toPx()
                if (t > 0f) drawCircle(Color.White, t / 2, Offset(size.width * frac, size.height / 2))
            }
            if (scrub != null) {
                ScrubBubble(
                    c,
                    xPx = widthPx * frac,
                    widthPx = widthPx,
                )
            }
        }
        Text(
            if (dur > 0) TimeText.remaining(shown, dur) else "",
            color = Color.White,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.End,
            modifier = Modifier.widthIn(min = 92.dp),
        )
    }
}

/** Time bubble above the scrub target: target time, change and speed. */
@Composable
private fun ScrubBubble(c: PlayerController, xPx: Float, widthPx: Float) {
    val s = c.scrub ?: return
    val density = LocalDensity.current
    val bubbleW = 210.dp
    val bubbleWPx = with(density) { bubbleW.toPx() }
    val left = (xPx - bubbleWPx / 2).coerceIn(0f, (widthPx - bubbleWPx).coerceAtLeast(0f))
    Column(
        Modifier
            .wrapContentHeight(align = Alignment.Bottom, unbounded = true)
            .offset(x = with(density) { left.toDp() }, y = (-30).dp)
            .width(bubbleW)
            .background(Color.White, RoundedCornerShape(14.dp))
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(TimeText.clock(s.targetMs), color = Color.Black, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                TimeText.signed(s.targetMs - s.startMs),
                color = Color(0xFF0369A1),
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(12.dp))
            Icon(
                if (s.direction > 0) Icons.Rounded.FastForward else Icons.Rounded.FastRewind,
                contentDescription = null,
                tint = Color.Black,
                modifier = Modifier.size(20.dp),
            )
            Text("${s.speed}x", color = Color.Black, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Spinning circular arrow with "10", "+20", "+30" on the side of the tap. */
@Composable
internal fun SeekIndicators(c: PlayerController) {
    val tap = c.tapSeek
    Box(Modifier.fillMaxSize()) {
        for (dir in listOf(-1, 1)) {
            AnimatedVisibility(
                visible = tap != null && tap.direction == dir,
                enter = fadeIn(tween(120)),
                exit = fadeOut(tween(PlayerLook.MEDIUM)),
                modifier = Modifier
                    .align(if (dir < 0) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 150.dp),
            ) {
                val rot = remember { Animatable(0f) }
                LaunchedEffect(c.tapSeek?.serial) {
                    if (c.tapSeek?.direction == dir) rot.animateTo(rot.value + 360f * dir, tween(450, easing = FastOutSlowInEasing))
                }
                val label = c.tapSeek?.takeIf { it.direction == dir }?.label ?: ""
                Box(
                    Modifier
                        .size(124.dp)
                        .background(Color(0x66000000), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(
                        Modifier
                            .size(96.dp)
                            .graphicsLayer { rotationZ = rot.value },
                    ) { drawCircleArrow(dir) }
                    Text(
                        label,
                        color = Color.White,
                        fontSize = if (label.length > 2) 24.sp else 28.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
    }
}

/** A ring with a gap at the top and an arrow head, clockwise for forward. */
private fun DrawScope.drawCircleArrow(dir: Int) {
    val stroke = 5.dp.toPx()
    val radius = size.minDimension / 2 - stroke * 2
    val c = Offset(size.width / 2, size.height / 2)
    val start = if (dir > 0) -60f else -120f
    val sweep = if (dir > 0) 300f else -300f
    drawArc(
        Color.White, start, sweep, false,
        topLeft = Offset(c.x - radius, c.y - radius), size = Size(radius * 2, radius * 2),
        style = Stroke(stroke, cap = StrokeCap.Round),
    )
    val end = Math.toRadians((start + sweep).toDouble())
    val px = c.x + radius * cos(end).toFloat()
    val py = c.y + radius * sin(end).toFloat()
    // Tangent in the direction of travel, and the outward normal.
    val tx = (-sin(end) * dir).toFloat()
    val ty = (cos(end) * dir).toFloat()
    val nx = cos(end).toFloat()
    val ny = sin(end).toFloat()
    val head = stroke * 2.6f
    val path = Path().apply {
        moveTo(px + tx * head, py + ty * head)
        lineTo(px + nx * head * 0.9f, py + ny * head * 0.9f)
        lineTo(px - nx * head * 0.9f, py - ny * head * 0.9f)
        close()
    }
    drawPath(path, Color.White)
}

/** Big pause or play icon that fades in and out. */
@Composable
internal fun PauseFlash(c: PlayerController) {
    val f = c.flash ?: return
    key(f.serial) {
        val a = remember { Animatable(0f) }
        LaunchedEffect(Unit) {
            a.animateTo(1f, tween(160))
            delay(260)
            a.animateTo(0f, tween(320))
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .alpha(a.value)
                    .scale(0.8f + 0.2f * a.value)
                    .size(132.dp)
                    .background(Color(0x80000000), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    if (f.paused) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(78.dp),
                )
            }
        }
    }
}
