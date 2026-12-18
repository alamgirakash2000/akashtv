package com.akashtv.ui.shell

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.akashtv.data.db.ProfileEntity
import com.akashtv.ui.common.Avatar
import com.akashtv.ui.common.BrandLogo
import com.akashtv.ui.nav.Route
import com.akashtv.ui.start.avatarColor
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.AkashColors.Background
import com.akashtv.ui.theme.Dimens

private fun iconOf(r: Route): ImageVector = when (r) {
    Route.Search -> Icons.Rounded.Search
    Route.Home -> Icons.Rounded.Home
    Route.Live -> Icons.Rounded.LiveTv
    Route.Movies -> Icons.Rounded.Movie
    Route.Series -> Icons.Rounded.Tv
    Route.MyList -> Icons.Rounded.Bookmarks
    else -> Icons.Rounded.Settings
}

fun labelOf(r: Route): String = when (r) {
    Route.Search -> "Search"
    Route.Home -> "Home"
    Route.Live -> "Live TV"
    Route.Movies -> "Movies"
    Route.Series -> "Series"
    Route.MyList -> "My List"
    Route.Settings -> "Settings"
    else -> ""
}

private val ExpandedScrim = Brush.horizontalGradient(
    0f to Background,
    0.55f to Background.copy(alpha = 0.94f),
    1f to Color.Transparent,
)
private val CollapsedEdge = Brush.horizontalGradient(
    0f to Background,
    1f to Color.Transparent,
)

/**
 * Left sidebar. Collapsed to icons while browsing. When focus moves into it, it widens and the
 * labels fade in over 200 ms. Focus always enters on the page that is open.
 */
@Composable
fun Sidebar(
    selected: Route,
    profile: ProfileEntity?,
    onSelect: (Route) -> Unit,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (expanded) Dimens.SidebarExpanded else Dimens.SidebarCollapsed, tween(200), label = "sidebar")
    val labels by animateFloatAsState(if (expanded) 1f else 0f, tween(200), label = "labels")
    val requesters = remember { Route.top.associateWith { FocusRequester() } }
    val profileRequester = remember { FocusRequester() }

    Box(modifier.fillMaxHeight()) {
        // Pre-made gradient instead of a blur. Wider while open so the page behind dims.
        if (expanded) {
            Box(Modifier.fillMaxHeight().width(520.dp).background(ExpandedScrim))
        } else {
            // Solid under the icons, so nothing that scrolls left (posters, the hero) ever shows
            // behind them. A short fade after it softens the cut. Rows start at 116 dp.
            Box(Modifier.fillMaxHeight().width(96.dp).background(Background))
            Box(Modifier.fillMaxHeight().padding(start = 96.dp).width(16.dp).background(CollapsedEdge))
        }
        Column(
            Modifier
                .fillMaxHeight()
                .width(width)
                .padding(vertical = 26.dp)
                .onFocusChanged { expanded = it.hasFocus }
                .focusProperties {
                    onEnter = {
                        val r = requesters[selected] ?: requesters.getValue(Route.Home)
                        r.requestFocus()
                    }
                }
                .focusGroup(),
        ) {
            Box(Modifier.height(40.dp).padding(start = 18.dp)) {
                if (labels > 0.01f) {
                    BrandLogo(Modifier.graphicsLayer { alpha = labels }, height = 26.dp)
                }
            }
            Spacer(Modifier.weight(0.6f))
            for (r in Route.top) {
                SideItem(
                    icon = iconOf(r),
                    label = labelOf(r),
                    labelAlpha = labels,
                    selected = r == selected,
                    onClick = { onSelect(r) },
                    modifier = Modifier.focusRequester(requesters.getValue(r)),
                )
            }
            Spacer(Modifier.weight(1f))
            Surface(
                onClick = onProfile,
                modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth().focusRequester(profileRequester),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(26.dp)),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                glow = ClickableSurfaceDefaults.glow(),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = Color.Transparent,
                    focusedContainerColor = Color.White,
                    contentColor = AkashColors.TextSecondary,
                    focusedContentColor = AkashColors.Navy,
                ),
            ) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Avatar(profile?.name ?: "A", profile?.let { avatarColor(it) } ?: AkashColors.Accent, 36.dp)
                    if (labels > 0.01f) {
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.graphicsLayer { alpha = labels }) {
                            Text(profile?.name ?: "", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                            Text("Switch profile", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideItem(
    icon: ImageVector,
    label: String,
    labelAlpha: Float,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.padding(horizontal = 12.dp, vertical = 3.dp).fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(24.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            focusedContainerColor = Color.White,
            contentColor = if (selected) AkashColors.TextPrimary else AkashColors.TextMuted,
            focusedContentColor = AkashColors.Navy,
        ),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box {
                Icon(icon, contentDescription = label, modifier = Modifier.size(24.dp))
                if (selected) {
                    Box(
                        Modifier
                            .align(Alignment.BottomCenter)
                            .offset(y = 8.dp)
                            .size(width = 14.dp, height = 3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(AkashColors.Accent),
                    )
                }
            }
            if (labelAlpha > 0.01f) {
                Spacer(Modifier.width(18.dp))
                Text(
                    label,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                    modifier = Modifier.graphicsLayer { alpha = labelAlpha; translationX = (1f - labelAlpha) * -12f },
                    maxLines = 1,
                )
            }
        }
    }
}
