package com.akashtv.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.akashtv.R
import com.akashtv.data.HomeRow
import com.akashtv.data.db.TitleEntity
import com.akashtv.graph
import com.akashtv.trailer.TrailerBackdrop
import com.akashtv.ui.StartTiming
import com.akashtv.ui.common.BrandLogo
import com.akashtv.ui.common.TvChip
import com.akashtv.ui.common.CardRowArrangement
import com.akashtv.ui.common.ContinueCard
import com.akashtv.ui.common.EmptyMessage
import com.akashtv.ui.common.Format
import com.akashtv.ui.common.ImdbBadge
import com.akashtv.ui.common.ChannelLogo
import com.akashtv.ui.common.LiveBadge
import com.akashtv.ui.common.LiveTile
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.MetaRow
import com.akashtv.ui.common.Play
import com.akashtv.ui.common.PosterCard
import com.akashtv.ui.common.ProgressLine
import com.akashtv.ui.common.RestoreFocus
import com.akashtv.ui.common.RowTitle
import com.akashtv.ui.common.focusKey
import com.akashtv.ui.common.isDown
import com.akashtv.ui.common.rememberPivot
import com.akashtv.ui.images.Images
import com.akashtv.ui.nav.Navigator
import com.akashtv.ui.nav.Route
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.Dimens
import com.akashtv.ui.theme.familyFor
import kotlinx.coroutines.launch

private val HomePosterW = 120.dp
private val HomePosterH = 180.dp
private val InfoStart = Dimens.SidebarCollapsed + 40.dp
private val RowsTop = 292.dp

private val HeroLeft = Brush.horizontalGradient(
    0f to AkashColors.Background,
    0.22f to AkashColors.Background.copy(alpha = 0.92f),
    0.5f to AkashColors.Background.copy(alpha = 0.45f),
    0.78f to Color.Transparent,
)
private val HeroBottom = Brush.verticalGradient(
    0f to Color.Transparent,
    0.5f to AkashColors.Background.copy(alpha = 0.35f),
    0.8f to AkashColors.Background.copy(alpha = 0.9f),
    1f to AkashColors.Background,
)

fun cardKey(rowKey: String, itemKey: String) = "$rowKey/$itemKey"

@Composable
fun HomeScreen(nav: Navigator) {
    val context = LocalContext.current
    val graph = context.graph
    val vm: HomeViewModel = viewModel { HomeViewModel(graph) }
    val rows by vm.rows.collectAsState()
    val hero by vm.hero.hero.collectAsState()
    val trailer by vm.hero.trailerActive.collectAsState()
    val memory = LocalFocusMemory.current
    val scope = rememberCoroutineScope()

    // The trailer waits while the screen is hidden or the player is open.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> vm.hero.paused = false
                Lifecycle.Event.ON_PAUSE -> vm.hero.paused = true
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        vm.hero.paused = false
        onDispose {
            lifecycle.removeObserver(obs)
            vm.hero.paused = true
        }
    }

    val list = rows
    // Home opens on the last thing watched, else on the first Top Picks title, never on a channel.
    val startIndex = list?.let { HomeStart.rowIndex(it) }
    val startRow = startIndex?.let { list.getOrNull(it) }
    val firstKey = startRow?.let { r -> firstItemKey(r)?.let { cardKey(r.key, it) } }
    var atStart by remember { mutableStateOf(true) }

    LaunchedEffect(list != null) { if (list != null) StartTiming.log("home rows shown") }
    // Once the hero has drawn (or there is nothing to show), background work may start.
    val heroReady = hero != null || list?.isEmpty() == true
    LaunchedEffect(heroReady) {
        if (!heroReady) return@LaunchedEffect
        withFrameNanos { }
        StartTiming.once("home hero shown")
        graph.sync.homeShown()
    }
    LaunchedEffect(startIndex != null) {
        if (startIndex != null && startIndex > 0 && memory.lastKey == null) vm.column.scrollToItem(startIndex)
    }
    if (list != null && list.isNotEmpty()) {
        RestoreFocus(memory) { firstKey != null && memory.focus(firstKey) }
    }

    BackHandler(enabled = !atStart && firstKey != null) {
        scope.launch {
            vm.column.scrollToItem(startIndex ?: 0)
            startRow?.let { vm.rowState(it.key).scrollToItem(0) }
            firstKey?.let { memory.focus(it) }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(AkashColors.Background)
            .onPreviewKeyEvent { e ->
                if (e.isDown()) vm.hero.keyPressed()
                false
            },
    ) {
        Crossfade(targetState = hero, animationSpec = tween(300), label = "hero") { h ->
            if (h != null) Hero(h, active = trailer && h == hero)
        }
        BrandLogo(Modifier.padding(start = InfoStart, top = 22.dp), height = 22.dp)
        // A newer AkashTV is on GitHub. Up from the rows reaches it, OK opens Settings > About.
        val update by graph.updates.available.collectAsState(initial = null)
        update?.let { tag ->
            TvChip(
                "Update available: ${tag.removePrefix("v")}",
                selected = false,
                onClick = {
                    com.akashtv.ui.settings.SettingsLink.open = com.akashtv.ui.settings.Section.ABOUT
                    nav.select(Route.Settings)
                },
                modifier = Modifier.align(Alignment.TopEnd).padding(top = 16.dp, end = 40.dp).focusKey("home:update"),
            )
        }

        when {
            list == null -> Unit
            list.isEmpty() -> EmptyMessage(
                "Your library is still loading",
                "Rows appear here as soon as the catalog is ready.",
                Modifier.align(Alignment.Center),
            )
            else -> {
                // The focused card sits just under its row title, at the top of the rows area.
                val colPivot = rememberPivot(38.dp)
                val rowPivot = rememberPivot(InfoStart)
                CompositionLocalProvider(LocalBringIntoViewSpec provides colPivot) {
                    LazyColumn(
                        state = vm.column,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = RowsTop)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(bottom = 300.dp),
                    ) {
                        items(list, key = { it.key }, contentType = { it::class }) { row ->
                            val rowIndex = list.indexOf(row)
                            Column(Modifier.fillMaxWidth()) {
                                RowTitle(row.title, Modifier.padding(start = InfoStart, bottom = 2.dp))
                                CompositionLocalProvider(LocalBringIntoViewSpec provides rowPivot) {
                                    HomeRowContent(
                                        row = row,
                                        state = vm.rowState(row.key),
                                        onFocusItem = { item ->
                                            vm.hero.focus(item)
                                            atStart = rowIndex == startIndex
                                        },
                                        onOpen = { id -> nav.push(Route.Details(id)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun firstItemKey(r: HomeRow): String? = when (r) {
    is HomeRow.Titles -> r.items.firstOrNull()?.id?.toString()
    is HomeRow.Continue -> r.items.firstOrNull()?.contentKey
    is HomeRow.Live -> r.items.firstOrNull()?.channel?.streamId?.toString()
}

@Composable
private fun HomeRowContent(
    row: HomeRow,
    state: androidx.compose.foundation.lazy.LazyListState,
    onFocusItem: (HeroItem) -> Unit,
    onOpen: (Long) -> Unit,
) {
    val context = LocalContext.current
    val graph = context.graph
    val scope = rememberCoroutineScope()
    val pad = PaddingValues(start = InfoStart, end = 80.dp, top = 10.dp, bottom = 20.dp)
    when (row) {
        is HomeRow.Titles -> LazyRow(state = state, contentPadding = pad, horizontalArrangement = CardRowArrangement) {
            items(row.items, key = { it.id }) { t ->
                PosterCard(
                    title = t,
                    width = HomePosterW,
                    height = HomePosterH,
                    onClick = { onOpen(t.id) },
                    onFocus = { onFocusItem(HeroItem.Title(t)) },
                    modifier = Modifier.focusKey(cardKey(row.key, t.id.toString())),
                )
            }
        }
        is HomeRow.Continue -> LazyRow(state = state, contentPadding = pad, horizontalArrangement = CardRowArrangement) {
            items(row.items, key = { it.contentKey }) { c ->
                ContinueCard(
                    item = c,
                    onClick = { scope.launch { Play.resume(context, graph, c) } },
                    onLongClick = { onOpen(c.title.id) },
                    onFocus = { onFocusItem(HeroItem.Title(c.title, c)) },
                    modifier = Modifier.focusKey(cardKey(row.key, c.contentKey)),
                )
            }
        }
        is HomeRow.Live -> LazyRow(state = state, contentPadding = pad, horizontalArrangement = CardRowArrangement) {
            items(row.items, key = { it.channel.streamId }) { c ->
                LiveTile(
                    card = c,
                    onClick = { Play.live(context, c.channel) },
                    onFocus = { onFocusItem(HeroItem.Channel(c)) },
                    modifier = Modifier.focusKey(cardKey(row.key, c.channel.streamId.toString())),
                )
            }
        }
    }
}

/** The top of Home: backdrop with pre-darkened gradients, logo or title, facts, intro and cast. */
@Composable
private fun Hero(item: HeroItem, active: Boolean) {
    Box(Modifier.fillMaxSize()) {
        when (item) {
            is HeroItem.Title -> {
                val t = item.title
                val backdrop = Images.backdrop(t.backdrop)
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .fillMaxWidth(0.8f)
                        .aspectRatio(16f / 9f),
                ) {
                    if (backdrop != null) {
                        TrailerBackdrop(
                            youtubeKey = t.trailerKey,
                            backdropUrl = backdrop,
                            active = active,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        PosterBackdrop(t)
                    }
                    Box(Modifier.fillMaxSize().background(HeroLeft))
                    Box(Modifier.fillMaxSize().background(HeroBottom))
                }
                TitleInfo(item, Modifier.padding(start = InfoStart, top = 62.dp))
            }
            is HeroItem.Channel -> {
                Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.8f).aspectRatio(16f / 9f)) {
                    Image(painterResource(R.drawable.brand_splash), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    Box(Modifier.fillMaxSize().background(HeroLeft))
                    Box(Modifier.fillMaxSize().background(HeroBottom))
                }
                ChannelInfo(item, Modifier.padding(start = InfoStart, top = 62.dp))
            }
        }
    }
}

/** Without a TMDB backdrop, a cropped and darkened poster still gives the hero some colour. */
@Composable
private fun PosterBackdrop(t: TitleEntity) {
    val url = Images.poster(t.poster) ?: return
    Box(Modifier.fillMaxSize()) {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = 0.55f)
    }
}

@Composable
private fun TitleInfo(item: HeroItem.Title, modifier: Modifier) {
    val t = item.title
    Column(modifier.width(470.dp)) {
        Box(Modifier.heightIn(min = 60.dp, max = 104.dp), contentAlignment = Alignment.BottomStart) {
            var logoFailed by remember(t.logo) { mutableStateOf(false) }
            val logo = Images.logo(t.logo)
            if (logo != null && !logoFailed) {
                AsyncImage(
                    model = logo,
                    contentDescription = t.name,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                    onError = { logoFailed = true },
                    modifier = Modifier.heightIn(max = 104.dp).widthIn(max = 330.dp),
                )
            } else {
                Text(
                    t.name,
                    style = MaterialTheme.typography.displaySmall.copy(fontFamily = familyFor(t.name), fontWeight = FontWeight.ExtraBold),
                    color = AkashColors.TextPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        val parts = Format.facts(t) + Format.genres(t, 2)
        MetaRow(parts, leading = t.imdbRating?.let { r -> { ImdbBadge(r) } })
        item.continueItem?.let { c ->
            Spacer(Modifier.height(12.dp))
            // OK on the card resumes right away, so the hero says what it will do.
            Row(verticalAlignment = Alignment.CenterVertically) {
                val verb = when {
                    c.newEpisode -> "New episode"
                    c.positionMs > 0 -> "Resume"
                    else -> "Play"
                }
                Text(
                    listOfNotNull(verb, c.episodeLabel).joinToString(" "),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = AkashColors.TextPrimary,
                    maxLines = 1,
                )
                Spacer(Modifier.width(14.dp))
                ProgressLine(c.progress, Modifier.width(160.dp))
                if (c.durationMs > 0) {
                    Spacer(Modifier.width(12.dp))
                    Text(
                        Format.left(c.durationMs - c.positionMs),
                        style = MaterialTheme.typography.labelLarge,
                        color = AkashColors.TextSecondary,
                        maxLines = 1,
                    )
                }
            }
            c.episode?.name?.takeIf { it.isNotBlank() }?.let { name ->
                Spacer(Modifier.height(4.dp))
                Text(name, style = MaterialTheme.typography.labelLarge, color = AkashColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        val overview = t.overview
        if (!overview.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                overview,
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = familyFor(overview)),
                color = AkashColors.TextSecondary,
                // The resume line and the episode name take room, so the text stays clear of the first row.
                maxLines = if (item.continueItem?.episode?.name.isNullOrBlank()) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        val cast = if (item.continueItem == null) Format.cast(t, 3) else emptyList()
        if (cast.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Starring " + cast.joinToString(", "),
                style = MaterialTheme.typography.labelLarge,
                color = AkashColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ChannelInfo(item: HeroItem.Channel, modifier: Modifier) {
    val c = item.card
    Column(modifier.width(470.dp)) {
        Box(Modifier.height(80.dp).widthIn(max = 200.dp), contentAlignment = Alignment.BottomStart) {
            ChannelLogo(c.channel.icon, c.channel.name, Modifier.size(124.dp, 72.dp))
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            LiveBadge()
            Spacer(Modifier.width(10.dp))
            Text(c.channel.name, style = MaterialTheme.typography.titleLarge, color = AkashColors.TextPrimary, maxLines = 1)
        }
        Spacer(Modifier.height(10.dp))
        val headline = c.label.ifEmpty { "No guide information" }
        // One line only, so the guide lines below never run into the first row. Long names get a smaller size first.
        val headStyle = if (headline.length > 30) MaterialTheme.typography.headlineSmall else MaterialTheme.typography.headlineMedium
        Text(headline, style = headStyle, color = AkashColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        c.now?.let { p ->
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${Format.time(p.start)} to ${Format.time(p.stop)}", style = MaterialTheme.typography.labelLarge, color = AkashColors.TextSecondary)
                Spacer(Modifier.width(12.dp))
                ProgressLine(c.progress, Modifier.width(140.dp), color = AkashColors.Live)
            }
        }
        c.next?.let { n ->
            Spacer(Modifier.height(8.dp))
            Text("Next: ${n.title} at ${Format.time(n.start)}", style = MaterialTheme.typography.labelLarge, color = AkashColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
