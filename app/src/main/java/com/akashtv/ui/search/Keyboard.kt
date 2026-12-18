package com.akashtv.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.SpaceBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.akashtv.ui.common.focusKey
import com.akashtv.ui.theme.AkashColors

/** Text editing rules of the on-screen keyboard. Kept apart from the UI so it can be tested. */
object KeyboardInput {
    const val MAX = 40

    val rows: List<String> = listOf("ABCDEF", "GHIJKL", "MNOPQR", "STUVWX", "YZ1234", "567890")

    fun type(text: String, key: Char): String {
        if (text.length >= MAX) return text
        return text + key.lowercaseChar()
    }

    /** No space at the start and never two spaces in a row. */
    fun space(text: String): String {
        if (text.isEmpty() || text.endsWith(' ') || text.length >= MAX) return text
        return "$text "
    }

    fun delete(text: String): String = text.dropLast(1)

    fun clear(@Suppress("UNUSED_PARAMETER") text: String): String = ""

    /** Text from the phone keyboard: same limits, one space at a time. */
    fun fromField(text: String): String =
        text.replace(Regex("\\s+"), " ").trimStart().take(MAX)
}

/** Large A to Z, 0 to 9 keyboard with space, delete and clear. */
@Composable
fun SearchKeyboard(onKey: (Char) -> Unit, onSpace: () -> Unit, onDelete: () -> Unit, onClear: () -> Unit, modifier: Modifier = Modifier) {
    val key = 44.dp
    val gap = 6.dp
    Column(modifier, verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in KeyboardInput.rows) {
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (c in row) {
                    Key(Modifier.focusKey("k:$c"), key, key, onClick = { onKey(c) }) {
                        Text(c.toString(), style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
            Key(Modifier.focusKey("k:space"), key * 2 + gap, key, onClick = onSpace) { KeyIcon(Icons.Rounded.SpaceBar) }
            Key(Modifier.focusKey("k:del"), key * 2 + gap, key, onClick = onDelete) { KeyIcon(Icons.AutoMirrored.Rounded.Backspace) }
            Key(Modifier.focusKey("k:clear"), key * 2 + gap, key, onClick = onClear) {
                Text("Clear", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun KeyIcon(icon: ImageVector) = Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))

@Composable
private fun Key(modifier: Modifier, w: Dp, h: Dp, onClick: () -> Unit, content: @Composable () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(w).height(h),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x14FFFFFF),
            contentColor = AkashColors.TextPrimary,
            focusedContainerColor = Color.White,
            focusedContentColor = AkashColors.Navy,
        ),
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
    }
}
