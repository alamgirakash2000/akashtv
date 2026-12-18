package com.akashtv.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.akashtv.ui.theme.AkashColors

/** Shared look for the player overlays. Sized for a TV seen from about three metres. */
internal object PlayerLook {
    val PadH = 52.dp
    val Panel = Color(0xF20A0E1F)
    val PanelEdge = Color(0x22FFFFFF)
    val Chip = Color(0x29FFFFFF)
    val Muted = Color(0xFFB9C0DA)
    val TopScrim = Brush.verticalGradient(0f to Color(0xD9000000), 0.6f to Color(0x66000000), 1f to Color.Transparent)
    val BottomScrim = Brush.verticalGradient(0f to Color.Transparent, 0.45f to Color(0x8C000000), 1f to Color(0xE6000000))
    val LeftScrim = Brush.horizontalGradient(0f to Color(0xF2000000), 0.5f to Color(0xB3000000), 1f to Color(0x59000000))
    const val FAST = 180
    const val MEDIUM = 240
}

/** Spinning ring used for buffering and reconnecting. */
@Composable
internal fun Spinner(size: Dp, stroke: Dp = 4.dp, color: Color = AkashColors.Accent, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "spin")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "angle")
    Canvas(modifier.size(size)) {
        val w = stroke.toPx()
        drawArc(
            color = color.copy(alpha = 0.25f), startAngle = 0f, sweepAngle = 360f, useCenter = false,
            topLeft = Offset(w / 2, w / 2), size = this.size.copy(this.size.width - w, this.size.height - w),
            style = Stroke(w),
        )
        drawArc(
            color = color, startAngle = angle, sweepAngle = 100f, useCenter = false,
            topLeft = Offset(w / 2, w / 2), size = this.size.copy(this.size.width - w, this.size.height - w),
            style = Stroke(w, cap = StrokeCap.Round),
        )
    }
}

/** Pill button used across the player: white when focused, glassy when not. */
@Composable
internal fun PillButton(
    label: String,
    icon: ImageVector?,
    focused: Boolean,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
) {
    val shape = RoundedCornerShape(26.dp)
    val fill = AkashColors.Accent.copy(alpha = if (focused) 0.5f else 0.35f)
    Box(
        modifier
            .scale(if (focused) 1.06f else 1f)
            .height(46.dp)
            .background(if (focused) Color.White else PlayerLook.Chip, shape)
            .drawBehind {
                // Fills from the left while a countdown runs.
                if (progress > 0f) {
                    drawRoundRect(
                        color = fill,
                        size = Size(size.width * progress.coerceIn(0f, 1f), size.height),
                        cornerRadius = CornerRadius(size.height / 2, size.height / 2),
                    )
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = if (focused) Color.Black else Color.White, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(
                label,
                color = if (focused) Color.Black else Color.White,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

/** Small rounded label with a dark glass background. */
@Composable
internal fun GlassPill(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(
        modifier
            .background(Color(0xD90A0E1F), RoundedCornerShape(24.dp))
            .padding(horizontal = 22.dp, vertical = 12.dp),
    ) { content() }
}

private class Holder<T>(var value: T?)

/** Keeps the last non-null value so content can stay on screen while it animates out. */
@Composable
internal fun <T : Any> rememberLast(value: T?): T? {
    val holder = remember { Holder<T>(null) }
    if (value != null) holder.value = value
    return holder.value
}
