package com.akashtv.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.akashtv.data.ContinueItem
import com.akashtv.data.LiveCard
import com.akashtv.data.db.PersonRow
import com.akashtv.data.db.TitleEntity
import com.akashtv.ui.images.Images
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.Dimens
import com.akashtv.ui.theme.familyFor

val LocalEnqueuer = staticCompositionLocalOf<VisibleEnqueuer?> { null }

private val CardShape = RoundedCornerShape(Dimens.CardRadius)

/**
 * The focusable shell of every card: scales to 1.08 with a white border and a soft shadow
 * when focused. The shadow is a platform elevation shadow, which costs nothing per frame.
 */
@Composable
fun FocusCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp,
    height: Dp,
    shape: Shape = CardShape,
    onLongClick: (() -> Unit)? = null,
    onFocus: (() -> Unit)? = null,
    focusScale: Float = Dimens.FocusScale,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .size(width, height)
            .shadow(if (focused) 14.dp else 0.dp, shape, clip = false)
            .onFocusChanged {
                if (it.isFocused != focused) {
                    focused = it.isFocused
                    if (it.isFocused) onFocus?.invoke()
                }
            },
        shape = ClickableSurfaceDefaults.shape(shape),
        scale = ClickableSurfaceDefaults.scale(focusedScale = focusScale, pressedScale = focusScale * 0.97f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.5.dp, Color.White), inset = 0.dp, shape = shape),
        ),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = AkashColors.Surface,
            focusedContainerColor = AkashColors.SurfaceHigh,
            pressedContainerColor = AkashColors.SurfaceHigh,
            contentColor = AkashColors.TextPrimary,
            focusedContentColor = AkashColors.TextPrimary,
        ),
    ) {
        content(focused)
    }
}

/** Name drawn under an image, so a missing or broken poster still shows something clean. */
@Composable
fun NamePlaceholder(name: String, modifier: Modifier = Modifier, sub: String? = null) {
    Box(
        modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(AkashColors.SurfaceHigh, AkashColors.Navy))),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(10.dp)) {
            Text(
                name,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = familyFor(name), fontWeight = FontWeight.SemiBold),
                color = AkashColors.TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
            if (sub != null) {
                Spacer(Modifier.height(4.dp))
                Text(sub, style = MaterialTheme.typography.labelSmall, color = AkashColors.TextMuted)
            }
        }
    }
}

@Composable
fun ProgressLine(progress: Float, modifier: Modifier = Modifier, color: Color = AkashColors.Progress, height: Dp = 3.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(2.dp)).background(AkashColors.ProgressTrack)) {
        Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(height).background(color))
    }
}

/** Poster card for movies and series. Shows the provider poster and name until TMDB art arrives. */
@Composable
fun PosterCard(
    title: TitleEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = Dimens.PosterW,
    height: Dp = Dimens.PosterH,
    onFocus: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    progress: Float? = null,
    showName: Boolean = false,
    /** A short note over a dimmed poster, such as "Not available right now". */
    note: String? = null,
) {
    val enqueuer = LocalEnqueuer.current
    LaunchedEffect(title.id, title.enrichState) { enqueuer?.see(title) }
    Column(Modifier.width(width)) {
        FocusCard(onClick, modifier, width, height, onLongClick = onLongClick, onFocus = onFocus) {
            NamePlaceholder(title.name, sub = title.year?.toString())
            val url = Images.poster(title.poster)
            if (url != null) {
                AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (progress != null && progress > 0f) {
                ProgressLine(progress, Modifier.align(Alignment.BottomCenter).padding(horizontal = 8.dp, vertical = 7.dp))
            }
            if (note != null) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f)), contentAlignment = Alignment.Center) {
                    Text(
                        note,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(8.dp),
                    )
                }
            }
        }
        if (showName) {
            Spacer(Modifier.height(7.dp))
            Text(
                title.name,
                style = MaterialTheme.typography.labelMedium.copy(fontFamily = familyFor(title.name)),
                color = AkashColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Continue Watching card: backdrop or poster, progress bar and "S2 E5". */
@Composable
fun ContinueCard(
    item: ContinueItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocus: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    width: Dp = Dimens.LandscapeW,
    height: Dp = Dimens.LandscapeH,
) {
    val t = item.title
    val enqueuer = LocalEnqueuer.current
    LaunchedEffect(t.id, t.enrichState) { enqueuer?.see(t) }
    FocusCard(onClick, modifier, width, height, onLongClick = onLongClick, onFocus = onFocus) {
        NamePlaceholder(t.name)
        val still = item.episode?.still
        val url = Images.backdropSmall(t.backdrop) ?: Images.still(still) ?: Images.poster(t.poster)
        if (url != null) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
        Box(Modifier.fillMaxSize().background(Scrim.cardBottom))
        Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                t.name,
                style = MaterialTheme.typography.titleSmall.copy(fontFamily = familyFor(t.name), fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            item.episodeLabel?.let {
                Text(it, style = MaterialTheme.typography.labelSmall, color = AkashColors.TextSecondary)
            }
            if (item.newEpisode) {
                Text("New episode", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = AkashColors.Progress)
            }
            Spacer(Modifier.height(5.dp))
            ProgressLine(item.progress)
        }
    }
}

/** Live channel card: logo, "Live now: A vs B" and how far the programme has run. */
@Composable
fun LiveTile(
    card: LiveCard,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onFocus: (() -> Unit)? = null,
    width: Dp = Dimens.LandscapeW,
    height: Dp = Dimens.LandscapeH,
) {
    FocusCard(onClick, modifier, width, height, onFocus = onFocus) { focused ->
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(AkashColors.SurfaceHigh, AkashColors.Navy))))
        Column(Modifier.fillMaxSize().padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ChannelLogo(card.channel.icon, card.channel.name, Modifier.size(64.dp, 40.dp))
                Spacer(Modifier.weight(1f))
                if (card.match?.live == true) LiveBadge()
            }
            Spacer(Modifier.weight(1f))
            Text(
                card.channel.name,
                style = MaterialTheme.typography.labelMedium,
                color = if (focused) AkashColors.TextPrimary else AkashColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                card.label.ifEmpty { "Live channel" },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (card.now != null) {
                Spacer(Modifier.height(5.dp))
                ProgressLine(card.progress, color = AkashColors.Live)
            }
        }
    }
}

/**
 * Channel logo on a light plate. Most provider logos are made for a white page and many have
 * dark letters, which vanish on the dark cards without it.
 */
@Composable
fun ChannelLogo(url: String?, name: String, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(6.dp)).background(LogoPlate), contentAlignment = Alignment.Center) {
        if (url.isNullOrBlank()) {
            Text(name.take(3).uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = AkashColors.Navy)
        } else {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(4.dp))
        }
    }
}

private val LogoPlate = Color(0xFFEEF0F5)

@Composable
fun LiveBadge(modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(AkashColors.Live).padding(horizontal = 6.dp, vertical = 2.dp)) {
        Text("LIVE", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, fontSize = 10.sp), color = Color.White)
    }
}

/** Round photo of a cast member with the name and the character. */
@Composable
fun PersonCard(person: PersonRow, onClick: () -> Unit, modifier: Modifier = Modifier, onFocus: (() -> Unit)? = null) {
    Column(Modifier.width(104.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        FocusCard(onClick, modifier, 88.dp, 88.dp, shape = CircleShape, onFocus = onFocus) {
            NamePlaceholder(person.name.split(' ').mapNotNull { it.firstOrNull()?.toString() }.take(2).joinToString(""))
            val url = Images.profile(person.profile)
            if (url != null) {
                AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(person.name, style = MaterialTheme.typography.labelMedium, color = AkashColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        val role = if (person.role == 1) "Director" else person.character
        if (!role.isNullOrBlank()) {
            Text(role, style = MaterialTheme.typography.labelSmall, color = AkashColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

/** Row title above a row of cards. */
@Composable
fun RowTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge.copy(fontFamily = familyFor(text)),
        color = AkashColors.TextPrimary,
        modifier = modifier,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

object Scrim {
    val cardBottom = Brush.verticalGradient(0.35f to Color.Transparent, 1f to Color(0xE6000000))
}

/** Spacing helper for horizontal card rows. */
val CardRowArrangement = Arrangement.spacedBy(Dimens.CardGap)
