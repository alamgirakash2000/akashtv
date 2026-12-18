package com.akashtv.ui.search

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.akashtv.AppGraph
import com.akashtv.core.rec.Signal
import com.akashtv.data.db.TitleEntity
import com.akashtv.data.search.SearchAnswer
import com.akashtv.data.search.SearchItem
import com.akashtv.graph
import com.akashtv.ui.common.EmptyMessage
import com.akashtv.ui.common.FocusCard
import com.akashtv.ui.common.GentleSpec
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.Play
import com.akashtv.ui.common.PosterCard
import com.akashtv.ui.common.RestoreFocus
import com.akashtv.ui.common.TvChip
import com.akashtv.ui.common.TvTextField
import com.akashtv.ui.common.focusKey
import com.akashtv.ui.common.refreshTitlesOnEnrich
import com.akashtv.ui.nav.Navigator
import com.akashtv.ui.nav.Route
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.Dimens
import com.akashtv.ui.theme.familyFor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A search that arrives from outside, for example a Fire TV voice search or an akashtv://search link. */
object DeepLink {
    val query = MutableStateFlow<String?>(null)
}

class SearchViewModel(private val graph: AppGraph) : ViewModel() {
    val query = MutableStateFlow("")
    val answer = MutableStateFlow<SearchAnswer?>(null)
    /** Title rows of the answer, kept fresh as enrichment finishes. */
    val titles = MutableStateFlow<List<TitleEntity>>(emptyList())
    val grid = LazyGridState()
    @Volatile private var taste: Map<String, Double> = emptyMap()

    init {
        viewModelScope.launch { taste = withContext(Dispatchers.Default) { buildTaste() } }
        viewModelScope.launch {
            query.collectLatest { q ->
                if (q.isBlank()) {
                    answer.value = null
                    titles.value = emptyList()
                    return@collectLatest
                }
                // A short pause so a burst of key presses runs one search, not five.
                delay(70)
                val t = taste
                val a = graph.search.search(q) { title -> score(title, t) }
                Log.i("AkashSearch", "query=\"$q\" took=${a.tookMs}ms results=${a.items.size}")
                answer.value = a
                titles.value = a.items.filterIsInstance<SearchItem.Title>().map { it.title }
                grid.scrollToItem(0)
            }
        }
        refreshTitlesOnEnrich(graph, viewModelScope, titles)
    }

    fun set(q: String) {
        query.value = q
    }

    /** Genre and language weights from what the profile finished or liked. */
    private suspend fun buildTaste(): Map<String, Double> {
        val history = graph.users.interactions()
        val counts = HashMap<String, Double>()
        for (i in history) {
            val w = when (i.signal) {
                Signal.LIKED, Signal.FINISHED -> 1.0
                Signal.STARTED -> 0.4
                Signal.DISLIKED -> -1.0
                else -> 0.0
            }
            if (w == 0.0) continue
            val t = graph.db.titles().get(i.titleId) ?: continue
            t.genres?.split('|')?.forEach { g -> counts["g:$g"] = (counts["g:$g"] ?: 0.0) + w }
            (t.originalLanguage ?: t.langHint)?.let { l -> counts["l:$l"] = (counts["l:$l"] ?: 0.0) + w }
        }
        val max = counts.values.maxOrNull()?.takeIf { it > 0 } ?: return emptyMap()
        return counts.mapValues { (it.value / max).coerceIn(-1.0, 1.0) }
    }

    private fun score(t: TitleEntity, taste: Map<String, Double>): Double {
        if (taste.isEmpty()) return 0.0
        val g = t.genres?.split('|')?.mapNotNull { taste["g:$it"] }?.maxOrNull() ?: 0.0
        val l = (t.originalLanguage ?: t.langHint)?.let { taste["l:$it"] } ?: 0.0
        return (0.7 * g + 0.3 * l).coerceIn(0.0, 1.0)
    }
}

@Composable
fun SearchScreen(nav: Navigator) {
    val context = LocalContext.current
    val graph = context.graph
    val vm: SearchViewModel = viewModel { SearchViewModel(graph) }
    val query by vm.query.collectAsState()
    val answer by vm.answer.collectAsState()
    val titles by vm.titles.collectAsState()
    val memory = LocalFocusMemory.current
    val link by DeepLink.query.collectAsState()

    LaunchedEffect(link) {
        link?.let {
            vm.set(KeyboardInput.fromField(it))
            DeepLink.query.value = null
        }
    }
    RestoreFocus(memory) { memory.focus("k:A") }

    Row(Modifier.fillMaxSize().padding(start = Dimens.SidebarCollapsed + 30.dp, top = 26.dp)) {
        Column(Modifier.width(318.dp).fillMaxHeight()) {
            TvTextField(
                value = query,
                onValueChange = { vm.set(KeyboardInput.fromField(it)) },
                label = "Search",
                placeholder = "Titles, people, genres",
                imeAction = ImeAction.Search,
            )
            Spacer(Modifier.height(8.dp))
            val a = answer
            val chips = buildList {
                a?.didYouMean?.let { add("dym" to it) }
                a?.suggestions?.filter { !it.equals(a.didYouMean, true) && !it.equals(query, true) }?.take(4)?.forEach { add("s" to it) }
            }
            Box(Modifier.height(40.dp)) {
                if (chips.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(vertical = 3.dp, horizontal = 2.dp)) {
                        items(chips, key = { it.first + it.second }) { (kind, text) ->
                            TvChip(
                                if (kind == "dym") "Did you mean $text?" else text,
                                selected = kind == "dym",
                                onClick = { vm.set(KeyboardInput.fromField(text.lowercase())) },
                                modifier = Modifier.focusKey("sg:$text"),
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SearchKeyboard(
                onKey = { vm.set(KeyboardInput.type(query, it)) },
                onSpace = { vm.set(KeyboardInput.space(query)) },
                onDelete = { vm.set(KeyboardInput.delete(query)) },
                onClear = { vm.set(KeyboardInput.clear(query)) },
            )
        }
        Spacer(Modifier.width(26.dp))
        Column(Modifier.weight(1f).fillMaxHeight()) {
            val a = answer
            when {
                query.isBlank() -> EmptyMessage("Find something to watch", "Type a title, an actor, a genre or a language. Bangla works in both scripts.")
                a == null -> Unit
                a.items.isEmpty() -> EmptyMessage("No results for \"$query\"", a.didYouMean?.let { "Did you mean $it?" })
                else -> Results(a, titles, vm.grid, nav)
            }
        }
    }
}

@Composable
private fun Results(a: SearchAnswer, titles: List<TitleEntity>, grid: LazyGridState, nav: Navigator) {
    val context = LocalContext.current
    val channels = a.items.filterIsInstance<SearchItem.Channel>().take(10)
    val why = a.items.filterIsInstance<SearchItem.Title>().associate { it.title.id to it.why }
    CompositionLocalProvider(LocalBringIntoViewSpec provides GentleSpec) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(5),
            state = grid,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(end = 30.dp, top = 8.dp, bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "head") {
                Text(if (a.items.size == 1) "1 result" else "${a.items.size} results", style = MaterialTheme.typography.labelMedium, color = AkashColors.TextMuted)
            }
            items(titles, key = { it.id }) { t ->
                Column {
                    PosterCard(t, width = 106.dp, height = 159.dp, showName = true, onClick = { nav.push(Route.Details(t.id)) }, modifier = Modifier.focusKey("t:${t.id}"))
                    why[t.id]?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall.copy(fontFamily = familyFor(it)), color = AkashColors.Accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(106.dp))
                    }
                }
            }
            if (channels.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "chhead") {
                    Text("Live channels", style = MaterialTheme.typography.titleMedium, color = AkashColors.TextPrimary, modifier = Modifier.padding(top = 8.dp))
                }
                items(channels, key = { "c" + it.channel.streamId }) { c ->
                    Column {
                        FocusCard(onClick = { Play.live(context, c.channel) }, modifier = Modifier.focusKey("c:${c.channel.streamId}"), width = 106.dp, height = 64.dp) {
                            Box(Modifier.fillMaxSize().background(AkashColors.SurfaceHigh), contentAlignment = Alignment.Center) {
                                if (!c.channel.icon.isNullOrBlank()) {
                                    AsyncImage(model = c.channel.icon, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(8.dp))
                                } else {
                                    Text(c.channel.name.take(10), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(c.channel.name, style = MaterialTheme.typography.labelMedium, color = AkashColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(106.dp))
                    }
                }
            }
        }
    }
}
