package com.akashtv.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.akashtv.data.db.ContentKeys
import com.akashtv.data.db.EpisodeEntity
import com.akashtv.data.db.Kind
import com.akashtv.data.db.TitleEntity
import com.akashtv.data.db.VodEntity
import com.akashtv.data.db.WatchEntity
import com.akashtv.graph
import com.akashtv.player.PlayRequest
import com.akashtv.trailer.TrailerBackdrop
import com.akashtv.trailer.Trailers
import com.akashtv.ui.common.CardRowArrangement
import com.akashtv.ui.common.FocusCard
import com.akashtv.ui.common.Format
import com.akashtv.ui.common.GentleSpec
import com.akashtv.ui.common.IconTvButton
import com.akashtv.ui.common.ImdbBadge
import com.akashtv.ui.common.ListRow
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.MetaRow
import com.akashtv.ui.common.NamePlaceholder
import com.akashtv.ui.common.PersonCard
import com.akashtv.ui.common.Play
import com.akashtv.ui.common.PosterCard
import com.akashtv.ui.common.ProgressLine
import com.akashtv.ui.common.RestoreFocus
import com.akashtv.ui.common.RowTitle
import com.akashtv.ui.common.TvButton
import com.akashtv.ui.common.TvChip
import com.akashtv.ui.common.TvDialog
import com.akashtv.ui.common.focusKey
import com.akashtv.ui.common.isDown
import com.akashtv.ui.images.Images
import com.akashtv.ui.nav.Navigator
import com.akashtv.ui.nav.Route
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.familyFor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged

private val Start = 56.dp

private val DetailLeft = Brush.horizontalGradient(
    0f to AkashColors.Background,
    0.3f to AkashColors.Background.copy(alpha = 0.9f),
    0.6f to AkashColors.Background.copy(alpha = 0.35f),
    1f to Color.Transparent,
)
private val DetailBottom = Brush.verticalGradient(
    0f to Color.Transparent,
    0.55f to AkashColors.Background.copy(alpha = 0.5f),
    1f to AkashColors.Background,
)

@Composable
fun DetailsScreen(titleId: Long, nav: Navigator) {
    val context = LocalContext.current
    val graph = context.graph
    val vm: DetailsViewModel = viewModel { DetailsViewModel(graph, titleId) }
    val title by vm.title.collectAsState()
    val extra by vm.extra.collectAsState()
    val episodes by vm.episodes.collectAsState()
    val watches by vm.watches.collectAsState()
    val state by vm.state.collectAsState()
    val prefs by vm.prefs.collectAsState()
    val trailerOn by vm.trailer.trailerActive.collectAsState()
    val message by vm.message.collectAsState()
    val episodesLoading by vm.episodesLoading.collectAsState()
    val memory = LocalFocusMemory.current
    val scope = rememberCoroutineScope()
    var menu by remember { mutableStateOf(false) }
    var versionDialog by remember { mutableStateOf(false) }
    var fixDialog by remember { mutableStateOf(false) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_RESUME -> vm.trailer.paused = false
                Lifecycle.Event.ON_PAUSE -> vm.trailer.paused = true
                else -> Unit
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); vm.trailer.paused = true }
    }
    LaunchedEffect(message) {
        if (message != null) {
            delay(2500)
            vm.message.value = null
        }
    }

    val t = title
    if (t == null) {
        Box(Modifier.fillMaxSize().background(AkashColors.Background))
        return
    }
    LaunchedEffect(Unit) { vm.logShown() }
    RestoreFocus(memory) { memory.focus("btn:play") }

    val versions = extra?.versions.orEmpty()
    val chosen = versions.firstOrNull { it.streamId == state?.versionStreamId } ?: versions.firstOrNull()
    val target = if (t.kind == Kind.MOVIE) NextUp.movie(watches, versions, chosen) else NextUp.series(episodes, watches)
    val seasons = remember(episodes) { episodes.map { it.season }.distinct().sorted() }
    val season by vm.season.collectAsState()
    LaunchedEffect(target?.episode?.id, seasons) {
        if (vm.season.value == null && seasons.isNotEmpty()) {
            vm.season.value = target?.episode?.season ?: seasons.first()
            // The episode row opens on the next episode to watch.
            val list = episodes.filter { it.season == vm.season.value }
            val idx = list.indexOfFirst { it.id == target?.episode?.id }
            if (idx > 0) vm.episodeRow.scrollToItem(idx)
        }
    }
    val scrolled by remember { derivedStateOf { vm.column.firstVisibleItemIndex > 0 || vm.column.firstVisibleItemScrollOffset > 120 } }

    fun play(fromStart: Boolean) {
        val tg = target ?: return
        scope.launch {
            val start = if (fromStart) 0L else if (tg.resumeMs > 0) PlayRequest.START_RESUME else 0L
            if (t.kind == Kind.MOVIE) Play.movie(context, graph, t, start, tg.vod)
            else tg.episode?.let { Play.episode(context, t, it, start) }
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(AkashColors.Background)
            .onPreviewKeyEvent { e -> if (e.isDown()) vm.trailer.keyPressed(); false },
    ) {
        // Backdrop with pre-darkened gradients. It dims as the page scrolls down.
        Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(0.82f).aspectRatio(16f / 9f).graphicsLayer { alpha = if (scrolled) 0.35f else 1f }) {
            val backdrop = Images.backdrop(t.backdrop)
            if (backdrop != null) {
                TrailerBackdrop(t.trailerKey, backdrop, active = trailerOn && !scrolled, modifier = Modifier.fillMaxSize())
            } else {
                Images.poster(t.poster)?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = 0.5f) }
            }
            Box(Modifier.fillMaxSize().background(DetailLeft))
            Box(Modifier.fillMaxSize().background(DetailBottom))
        }

        CompositionLocalProvider(LocalBringIntoViewSpec provides GentleSpec) {
            LazyColumn(state = vm.column, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 60.dp)) {
                item(key = "header") {
                    Header(
                        t = t,
                        versions = versions,
                        chosen = chosen,
                        target = target,
                        inList = state?.inList == true,
                        rating = state?.rating ?: 0,
                        episodesLoading = episodesLoading && t.kind == Kind.SERIES && episodes.isEmpty(),
                        onPlay = { play(false) },
                        onStartOver = { play(true) },
                        onTrailer = {
                            Trailers.stopPreviews()
                            if (!Trailers.watch(context, t.trailerKey, t.name)) vm.message.value = "No trailer for this title yet"
                        },
                        onList = { vm.toggleList() },
                        onRate = { vm.rate(it) },
                        onMenu = { menu = true },
                        onVersion = { versionDialog = true },
                        onTopFocus = { scope.launch { vm.column.animateScrollToItem(0) } },
                    )
                }
                if (t.kind == Kind.SERIES && seasons.isNotEmpty()) {
                    item(key = "seasons") {
                        val seasonRequesters = remember(seasons) { seasons.associateWith { FocusRequester() } }
                        LazyRow(
                            state = vm.seasonRow,
                            contentPadding = PaddingValues(start = Start, end = 40.dp, top = 18.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            // Coming down from the buttons lands on the open season, not the nearest chip.
                            modifier = Modifier
                                .focusProperties { onEnter = { seasonRequesters[season]?.requestFocus() } }
                                .focusGroup(),
                        ) {
                            items(seasons, key = { it }) { s ->
                                TvChip(
                                    "Season $s",
                                    selected = s == season,
                                    onClick = { vm.season.value = s; scope.launch { vm.episodeRow.scrollToItem(0) } },
                                    modifier = Modifier.focusRequester(seasonRequesters.getValue(s)).focusKey("season:$s"),
                                )
                            }
                            item(key = "spoiler") {
                                TvChip(
                                    "Hide spoilers",
                                    selected = prefs.spoilerFree,
                                    onClick = { vm.setSpoilerFree(!prefs.spoilerFree) },
                                    modifier = Modifier.focusKey("spoiler"),
                                )
                            }
                        }
                    }
                    item(key = "episodes") {
                        val list = episodes.filter { it.season == season }
                        val byKey = watches.associateBy { it.contentKey }
                        LazyRow(
                            state = vm.episodeRow,
                            contentPadding = PaddingValues(start = Start, end = 60.dp, top = 12.dp, bottom = 10.dp),
                            horizontalArrangement = CardRowArrangement,
                        ) {
                            items(list, key = { it.id }) { e ->
                                val w = byKey[ContentKeys.episode(t.id, e)]
                                EpisodeCard(
                                    e = e,
                                    watch = w,
                                    hideSpoilers = prefs.spoilerFree && w?.finished != true,
                                    isNext = e.id == target?.episode?.id,
                                    onClick = {
                                        val start = if (w != null && !w.finished && w.positionMs > NextUp.MIN_PROGRESS_MS) PlayRequest.START_ASK else 0L
                                        Play.episode(context, t, e, start)
                                    },
                                    modifier = Modifier.focusKey("ep:${e.id}"),
                                )
                            }
                        }
                    }
                }
                val people = extra?.people.orEmpty()
                if (people.isNotEmpty()) {
                    item(key = "cast") {
                        Column(Modifier.padding(top = 18.dp)) {
                            RowTitle("Cast and crew", Modifier.padding(start = Start))
                            LazyRow(
                                state = vm.castRow,
                                contentPadding = PaddingValues(start = Start, end = 60.dp, top = 12.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(people.distinctBy { it.id }.take(20), key = { it.id }) { p ->
                                    PersonCard(p, onClick = { nav.push(Route.Person(p.id, p.name)) }, modifier = Modifier.focusKey("p:${p.id}"))
                                }
                            }
                        }
                    }
                }
                val more = extra?.moreLikeThis.orEmpty()
                if (more.isNotEmpty()) {
                    item(key = "more") {
                        Column(Modifier.padding(top = 18.dp)) {
                            RowTitle("More Like This", Modifier.padding(start = Start))
                            LazyRow(
                                state = vm.moreRow,
                                contentPadding = PaddingValues(start = Start, end = 60.dp, top = 12.dp, bottom = 10.dp),
                                horizontalArrangement = CardRowArrangement,
                            ) {
                                items(more, key = { it.id }) { m ->
                                    PosterCard(m, onClick = { nav.push(Route.Details(m.id)) }, width = 112.dp, height = 168.dp, modifier = Modifier.focusKey("m:${m.id}"))
                                }
                            }
                        }
                    }
                }
            }
        }

        message?.let {
            Box(
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 36.dp)
                    .background(Color(0xE61C2347), androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                    .padding(horizontal = 22.dp, vertical = 11.dp),
            ) {
                Text(it, style = MaterialTheme.typography.titleSmall, color = AkashColors.TextPrimary)
            }
        }
    }

    if (menu) {
        TvDialog(onDismiss = { menu = false }, width = 420.dp) {
            Text(t.name, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = familyFor(t.name)), color = AkashColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(12.dp))
            ListRow("Fix match", sub = "Wrong poster or info? Pick the right title.", onClick = { menu = false; fixDialog = true })
            ListRow("Mark as watched", sub = if (t.kind == Kind.SERIES) "Marks every episode as watched." else null, onClick = { menu = false; vm.markWatched() })
            if (versions.size > 1) ListRow("Version", value = chosen?.versionLabel, onClick = { menu = false; versionDialog = true })
            if (t.kind == Kind.SERIES) ListRow("Hide spoilers", value = if (prefs.spoilerFree) "On" else "Off", onClick = { vm.setSpoilerFree(!prefs.spoilerFree) })
        }
    }
    if (versionDialog) {
        TvDialog(onDismiss = { versionDialog = false }, width = 440.dp) {
            Text("Version", style = MaterialTheme.typography.headlineSmall, color = AkashColors.TextPrimary)
            Spacer(Modifier.height(4.dp))
            Text("AkashTV remembers your pick for this title.", style = MaterialTheme.typography.bodyMedium, color = AkashColors.TextMuted)
            Spacer(Modifier.height(12.dp))
            for (v in versions) {
                ListRow(versionName(v), selected = v.streamId == chosen?.streamId, value = v.container.uppercase(), onClick = {
                    vm.setVersion(v.streamId)
                    versionDialog = false
                })
            }
        }
    }
    if (fixDialog) {
        FixMatchDialog(t, onDismiss = { fixDialog = false }, onFixed = { newId ->
            fixDialog = false
            vm.message.value = "Match saved"
            if (newId != t.id) nav.replace(Route.Details(newId))
        })
    }
}

private fun versionName(v: VodEntity): String = v.versionLabel.ifBlank { "Original" }

@Composable
private fun Header(
    t: TitleEntity,
    versions: List<VodEntity>,
    chosen: VodEntity?,
    target: PlayTarget?,
    inList: Boolean,
    rating: Int,
    episodesLoading: Boolean,
    onPlay: () -> Unit,
    onStartOver: () -> Unit,
    onTrailer: () -> Unit,
    onList: () -> Unit,
    onRate: (Int) -> Unit,
    onMenu: () -> Unit,
    onVersion: () -> Unit,
    onTopFocus: () -> Unit,
) {
    Column(Modifier.padding(start = Start, top = 44.dp).width(560.dp)) {
        Box(Modifier.heightIn(min = 56.dp, max = 110.dp), contentAlignment = Alignment.BottomStart) {
            var logoFailed by remember(t.logo) { mutableStateOf(false) }
            val logo = Images.logo(t.logo)
            if (logo != null && !logoFailed) {
                AsyncImage(
                    model = logo,
                    contentDescription = t.name,
                    contentScale = ContentScale.Fit,
                    alignment = Alignment.BottomStart,
                    onError = { logoFailed = true },
                    modifier = Modifier.heightIn(max = 110.dp).widthIn(max = 360.dp),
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            t.imdbRating?.let { r ->
                ImdbBadge(r)
                Format.votes(t.imdbVotes)?.let { Text("  ($it)", style = MaterialTheme.typography.labelMedium, color = AkashColors.TextMuted) }
                Spacer(Modifier.width(14.dp))
            }
            t.tmdbRating?.let { r ->
                Text("TMDB ${String.format(Locale.US, "%.1f", r)}", style = MaterialTheme.typography.labelLarge, color = AkashColors.TextSecondary)
                Spacer(Modifier.width(14.dp))
            }
            MetaRow(Format.facts(t))
        }
        val genres = Format.genres(t, 4)
        val lang = Format.language(t)
        if (genres.isNotEmpty() || lang != null) {
            Spacer(Modifier.height(8.dp))
            MetaRow(genres + listOfNotNull(lang))
        }
        if (versions.size > 1) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Versions: " + versions.joinToString(", ") { versionName(it) },
                style = MaterialTheme.typography.labelLarge,
                color = AkashColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        t.overview?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, style = MaterialTheme.typography.bodyLarge.copy(fontFamily = familyFor(it)), color = AkashColors.TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        val credits = listOfNotNull(
            t.director?.let { (if (t.kind == Kind.SERIES) "Created by " else "Director: ") + it },
            Format.cast(t, 3).takeIf { it.isNotEmpty() }?.let { "Starring " + it.joinToString(", ") },
        )
        if (credits.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            for (c in credits) Text(c, style = MaterialTheme.typography.labelLarge, color = AkashColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val label = when {
                !t.available -> com.akashtv.ui.mylist.NOT_AVAILABLE
                target != null -> target.label
                episodesLoading -> "Loading episodes..."
                else -> "Play"
            }
            TvButton(label, onClick = onPlay, icon = Icons.Rounded.PlayArrow, primary = true, enabled = target != null && t.available, modifier = Modifier.focusKey("btn:play"), onFocus = onTopFocus)
            if (target != null && target.resumeMs > 0) {
                TvButton("Start Over", onClick = onStartOver, icon = Icons.Rounded.Replay, modifier = Modifier.focusKey("btn:over"), onFocus = onTopFocus)
            }
            TvButton("Trailer", onClick = onTrailer, icon = Icons.Rounded.Videocam, modifier = Modifier.focusKey("btn:trailer"), onFocus = onTopFocus)
            IconTvButton(if (inList) Icons.Rounded.Check else Icons.Rounded.Add, onClick = onList, selected = inList, modifier = Modifier.focusKey("btn:list"), onFocus = onTopFocus)
            IconTvButton(Icons.Rounded.ThumbUp, onClick = { onRate(1) }, selected = rating == 1, modifier = Modifier.focusKey("btn:like"), onFocus = onTopFocus)
            IconTvButton(Icons.Rounded.ThumbDown, onClick = { onRate(-1) }, selected = rating == -1, modifier = Modifier.focusKey("btn:dislike"), onFocus = onTopFocus)
            IconTvButton(Icons.Rounded.MoreHoriz, onClick = onMenu, modifier = Modifier.focusKey("btn:menu"), onFocus = onTopFocus)
        }
        if (versions.size > 1) {
            Spacer(Modifier.height(12.dp))
            TvChip("Version: ${chosen?.let { versionName(it) } ?: "Original"}", selected = false, onClick = onVersion, modifier = Modifier.focusKey("btn:version"))
        }
    }
}

@Composable
private fun EpisodeCard(
    e: EpisodeEntity,
    watch: WatchEntity?,
    hideSpoilers: Boolean,
    isNext: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val w = 236.dp
    // The focused still alone would scroll into view with its title and plot cut off below.
    val whole = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    Column(Modifier.width(w).bringIntoViewRequester(whole)) {
        FocusCard(onClick, modifier.onFocusChanged { if (it.isFocused) scope.launch { whole.bringIntoView() } }, w, 133.dp) {
            NamePlaceholder("E${e.episode}")
            val still = if (hideSpoilers) null else Images.still(e.still)
            if (still != null) {
                AsyncImage(model = still, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            val progress = when {
                watch == null -> 0f
                watch.finished -> 1f
                watch.durationMs > 0 -> watch.positionMs.toFloat() / watch.durationMs
                else -> 0f
            }
            if (progress > 0f) ProgressLine(progress, Modifier.align(Alignment.BottomCenter).padding(8.dp))
            if (isNext) {
                Box(Modifier.align(Alignment.TopStart).padding(8.dp).background(AkashColors.Accent, androidx.compose.foundation.shape.RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                    Text("UP NEXT", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = AkashColors.Navy)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "${e.episode}. ${e.name}",
            style = MaterialTheme.typography.titleSmall.copy(fontFamily = familyFor(e.name), fontWeight = FontWeight.SemiBold),
            color = AkashColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Format.runtime(e.runtimeMin)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = AkashColors.TextMuted) }
        val plot = e.plot
        if (!plot.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                if (hideSpoilers) "Plot hidden until you watch it." else plot,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = familyFor(plot)),
                color = AkashColors.TextSecondary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
