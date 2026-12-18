package com.akashtv.player.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.akashtv.player.MenuItem
import com.akashtv.player.MenuPage
import com.akashtv.player.NowNext
import com.akashtv.player.Panel
import com.akashtv.player.PlayerController
import com.akashtv.player.TrackItem
import com.akashtv.player.logic.TimeText
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.familyFor

private val rightEnter = slideInHorizontally(tween(PlayerLook.MEDIUM)) { it } + fadeIn(tween(PlayerLook.MEDIUM))
private val rightExit = slideOutHorizontally(tween(PlayerLook.FAST)) { it } + fadeOut(tween(PlayerLook.FAST))

/** Dim the picture a little behind any side panel. */
@Composable
internal fun PanelShade(c: PlayerController) {
    AnimatedVisibility(c.panel != null, enter = fadeIn(tween(PlayerLook.MEDIUM)), exit = fadeOut(tween(PlayerLook.FAST))) {
        Box(Modifier.fillMaxSize().background(Color(0x66000000)))
    }
}

@Composable
private fun PanelRow(
    text: String,
    focused: Boolean,
    selected: Boolean,
    modifier: Modifier = Modifier,
    trailing: String? = null,
    icon: ImageVector? = null,
    chevron: Boolean = false,
    showCheck: Boolean = true,
) {
    val fg = if (focused) Color.Black else if (selected) Color.White else Color(0xFFD7DBEA)
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(if (focused) Color.White else Color.Transparent, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showCheck) {
            Box(Modifier.width(34.dp)) {
                if (selected) Icon(Icons.Rounded.Check, null, tint = if (focused) Color.Black else AkashColors.Accent, modifier = Modifier.size(24.dp))
            }
        }
        if (icon != null) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(14.dp))
        }
        Text(
            text,
            color = fg,
            fontSize = 20.sp,
            fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Normal,
            fontFamily = familyFor(text),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) {
            Text(trailing, color = if (focused) Color(0xFF333333) else PlayerLook.Muted, fontSize = 18.sp, maxLines = 1)
        }
        if (chevron) {
            Icon(Icons.Rounded.ChevronRight, null, tint = fg, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun SidePanel(width: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(width)
                .background(
                    Brush.horizontalGradient(0f to Color(0xE60A0E1F), 0.08f to PlayerLook.Panel, 1f to PlayerLook.Panel),
                ),
        ) { content() }
    }
}

/** Down key: Netflix style audio and subtitle panel sliding in from the right. */
@Composable
internal fun TracksPanel(c: PlayerController) {
    val p = c.panel as? Panel.Tracks
    val last = rememberLast(p)
    AnimatedVisibility(p != null, enter = rightEnter, exit = rightExit) {
        val t = p ?: last ?: return@AnimatedVisibility
        SidePanel(660.dp) {
            Row(
                Modifier
                    .fillMaxSize()
                    .padding(start = 40.dp, end = 36.dp, top = 44.dp, bottom = 30.dp),
                horizontalArrangement = Arrangement.spacedBy(28.dp),
            ) {
                TrackColumn(
                    title = "Audio",
                    items = c.audioTracks,
                    focusIndex = t.audioIndex,
                    active = t.column == 0,
                    empty = "No audio tracks",
                    modifier = Modifier.weight(1f),
                )
                TrackColumn(
                    title = "Subtitles",
                    items = c.textTracks,
                    focusIndex = t.textIndex,
                    active = t.column == 1,
                    empty = "",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TrackColumn(
    title: String,
    items: List<TrackItem>,
    focusIndex: Int,
    active: Boolean,
    empty: String,
    modifier: Modifier,
) {
    val state = rememberLazyListState()
    LaunchedEffect(focusIndex, active) {
        if (items.isNotEmpty()) state.animateScrollToItem((focusIndex - 3).coerceAtLeast(0))
    }
    Column(modifier) {
        Text(
            title,
            color = if (active) Color.White else PlayerLook.Muted,
            fontSize = 24.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(start = 14.dp, bottom = 14.dp),
        )
        if (items.isEmpty()) {
            Text(empty, color = PlayerLook.Muted, fontSize = 18.sp, modifier = Modifier.padding(start = 14.dp))
        }
        LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 40.dp)) {
            itemsIndexed(items) { i, item ->
                PanelRow(item.label, focused = active && i == focusIndex, selected = item.selected)
            }
        }
    }
}

private fun menuIcon(item: MenuItem): ImageVector = when (item) {
    MenuItem.TRACKS -> Icons.Rounded.Subtitles
    MenuItem.SPEED -> Icons.Rounded.Speed
    MenuItem.SLEEP -> Icons.Rounded.Bedtime
    MenuItem.NIGHT -> Icons.Rounded.NightsStay
    MenuItem.STATS -> Icons.Rounded.Insights
    MenuItem.REPORT -> Icons.Rounded.Flag
}

private fun menuName(item: MenuItem): String = when (item) {
    MenuItem.TRACKS -> "Audio and subtitles"
    MenuItem.SPEED -> "Playback speed"
    MenuItem.SLEEP -> "Sleep timer"
    MenuItem.NIGHT -> "Night mode"
    MenuItem.STATS -> "Stats for nerds"
    MenuItem.REPORT -> "Report a problem"
}

/** Menu key: speed, sleep timer, night mode, stats and problem reports. */
@Composable
internal fun MenuPanel(c: PlayerController) {
    val p = c.panel as? Panel.Menu
    val last = rememberLast(p)
    AnimatedVisibility(p != null, enter = rightEnter, exit = rightExit) {
        val m = p ?: last ?: return@AnimatedVisibility
        SidePanel(500.dp) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(start = 36.dp, end = 36.dp, top = 44.dp),
            ) {
                val title = when (m.page) {
                    MenuPage.MAIN -> "Playback"
                    MenuPage.SPEED -> "Playback speed"
                    MenuPage.SLEEP -> "Sleep timer"
                    MenuPage.REPORT -> "Report a problem"
                }
                Text(title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 14.dp))
                if (m.page == MenuPage.REPORT) {
                    Spacer(Modifier.height(6.dp))
                    Text(c.request.title, color = PlayerLook.Muted, fontSize = 17.sp, fontFamily = familyFor(c.request.title), maxLines = 1, modifier = Modifier.padding(start = 14.dp))
                }
                Spacer(Modifier.height(20.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (m.page) {
                        MenuPage.MAIN -> c.menuItems().forEachIndexed { i, item ->
                            val sub = item == MenuItem.SPEED || item == MenuItem.SLEEP || item == MenuItem.REPORT || item == MenuItem.TRACKS
                            PanelRow(
                                menuName(item),
                                focused = i == m.index,
                                selected = false,
                                trailing = c.menuValue(item).takeIf { it.isNotEmpty() },
                                icon = menuIcon(item),
                                chevron = sub,
                                showCheck = false,
                            )
                        }
                        else -> {
                            val rows = c.menuRows(m.page)
                            val current = when (m.page) {
                                MenuPage.SPEED -> com.akashtv.player.speedLabel(c.speed)
                                MenuPage.SLEEP -> c.sleep?.label ?: "Off"
                                else -> null
                            }
                            rows.forEachIndexed { i, row ->
                                PanelRow(row, focused = i == m.index, selected = row == current, showCheck = m.page != MenuPage.REPORT)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** OK in live mode: channel list with now and next. */
@Composable
internal fun GuidePanel(c: PlayerController) {
    val p = c.panel as? Panel.Guide
    val last = rememberLast(p)
    AnimatedVisibility(
        p != null,
        enter = slideInHorizontally(tween(PlayerLook.MEDIUM)) { -it } + fadeIn(tween(PlayerLook.MEDIUM)),
        exit = slideOutHorizontally(tween(PlayerLook.FAST)) { -it } + fadeOut(tween(PlayerLook.FAST)),
    ) {
        val g = p ?: last ?: return@AnimatedVisibility
        val state = rememberLazyListState(initialFirstVisibleItemIndex = (g.index - 3).coerceAtLeast(0))
        LaunchedEffect(g.index) { state.animateScrollToItem((g.index - 3).coerceAtLeast(0)) }
        Box(
            Modifier
                .fillMaxHeight()
                .width(600.dp)
                .background(Brush.horizontalGradient(0f to PlayerLook.Panel, 0.92f to PlayerLook.Panel, 1f to Color(0xE60A0E1F))),
        ) {
            Column(Modifier.padding(start = 34.dp, end = 30.dp, top = 36.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LiveBadge()
                    Spacer(Modifier.width(14.dp))
                    Text("Channels", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text(TimeText.wallClock(c.clockMs), color = PlayerLook.Muted, fontSize = 20.sp)
                }
                Spacer(Modifier.height(18.dp))
                LazyColumn(state = state, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(bottom = 60.dp)) {
                    itemsIndexed(c.channels) { i, ch ->
                        GuideRow(
                            number = ch.number,
                            name = ch.name,
                            nn = c.guideData[ch.streamId],
                            nowMs = c.clockMs,
                            focused = i == g.index,
                            playing = i == c.channelIndex,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GuideRow(number: Int, name: String, nn: NowNext?, nowMs: Long, focused: Boolean, playing: Boolean) {
    val fg = if (focused) Color.Black else Color.White
    val sub = if (focused) Color(0xFF3A3F55) else PlayerLook.Muted
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (focused) Color.White else Color(0x14FFFFFF), RoundedCornerShape(12.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(number.toString(), color = sub, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(54.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, color = fg, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, fontFamily = familyFor(name), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (playing) {
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.size(10.dp).background(AkashColors.Live, CircleShape))
                }
            }
            val now = nn?.now
            Text(
                now?.title ?: "No guide information",
                color = sub,
                fontSize = 17.sp,
                fontFamily = familyFor(now?.title),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (now != null && now.endMs > now.startMs) {
                Spacer(Modifier.height(6.dp))
                ProgressLine(((nowMs - now.startMs).toFloat() / (now.endMs - now.startMs)).coerceIn(0f, 1f), dark = focused)
            }
            if (focused) {
                nn?.next?.let { next ->
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Next  ${TimeText.wallClock(next.startMs)}  ${next.title}",
                        color = sub,
                        fontSize = 16.sp,
                        fontFamily = familyFor(next.title),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun ProgressLine(fraction: Float, dark: Boolean = false, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .background(if (dark) Color(0x33000000) else Color(0x40FFFFFF), RoundedCornerShape(2.dp)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(4.dp)
                .background(if (dark) Color.Black else AkashColors.Accent, RoundedCornerShape(2.dp)),
        )
    }
}

@Composable
internal fun LiveBadge() {
    Box(
        Modifier
            .background(AkashColors.Live, RoundedCornerShape(6.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) {
        Text("LIVE", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp)
    }
}
