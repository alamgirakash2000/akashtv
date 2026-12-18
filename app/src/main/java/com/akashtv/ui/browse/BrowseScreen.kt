package com.akashtv.ui.browse

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.akashtv.AppGraph
import com.akashtv.core.dedup.Versions
import com.akashtv.data.Filters
import com.akashtv.data.SortBy
import com.akashtv.data.db.CategoryEntity
import com.akashtv.data.db.Kind
import com.akashtv.data.db.TitleEntity
import com.akashtv.graph
import com.akashtv.ui.common.EmptyMessage
import com.akashtv.ui.common.GentleSpec
import com.akashtv.ui.common.ListRow
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.PosterCard
import com.akashtv.ui.common.RestoreFocus
import com.akashtv.ui.common.TvChip
import com.akashtv.ui.common.TvDialog
import com.akashtv.ui.common.focusKey
import com.akashtv.ui.common.refreshTitlesOnEnrich
import com.akashtv.ui.nav.Navigator
import com.akashtv.ui.nav.Route
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.Dimens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Provider category names are mostly clean already. This trims separators and odd spacing. */
fun cleanCategoryName(name: String): String =
    name.replace(Regex("\\s*[|:]\\s*"), " ").replace(Regex("\\s+"), " ").trim()

class BrowseViewModel(private val graph: AppGraph, val kind: Int) : ViewModel() {
    val categories: StateFlow<List<CategoryEntity>> =
        (if (kind == Kind.MOVIE) graph.library.movieCategories() else graph.library.seriesCategories())
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** null is "All". */
    val category = MutableStateFlow<String?>(null)
    val sort = MutableStateFlow(SortBy.RECENT)
    val filters = MutableStateFlow(Filters())
    val titles = MutableStateFlow<List<TitleEntity>>(emptyList())
    val loading = MutableStateFlow(true)
    val languages = MutableStateFlow<List<String>>(emptyList())
    val genres = MutableStateFlow<List<String>>(emptyList())

    val grid = LazyGridState()
    val categoryList = LazyListState()
    private var focusJob: Job? = null

    init {
        viewModelScope.launch {
            combine(category, sort, filters) { c, s, f -> Triple(c, s, f) }.collectLatest { (c, s, f) ->
                loading.value = true
                val list = withContext(Dispatchers.Default) { graph.library.browse(kind, c, s, f) }
                titles.value = list
                loading.value = false
                grid.scrollToItem(0)
            }
        }
        viewModelScope.launch {
            languages.value = withContext(Dispatchers.Default) { graph.library.languagesOf(kind) }.take(12)
            genres.value = withContext(Dispatchers.Default) { graph.library.genresOf(kind) }.take(30)
        }
        refreshTitlesOnEnrich(graph, viewModelScope, titles)
    }

    /** Moving over the category list loads it after a short pause, like a TV guide. */
    fun focusCategory(id: String?) {
        focusJob?.cancel()
        if (id == category.value) return
        focusJob = viewModelScope.launch {
            delay(420)
            category.value = id
        }
    }

    fun selectCategory(id: String?) {
        focusJob?.cancel()
        category.value = id
    }
}

@Composable
fun BrowseScreen(kind: Int, nav: Navigator) {
    val graph = LocalContext.current.graph
    val vm: BrowseViewModel = viewModel(key = "browse$kind") { BrowseViewModel(graph, kind) }
    val cats by vm.categories.collectAsState()
    val category by vm.category.collectAsState()
    val sort by vm.sort.collectAsState()
    val filters by vm.filters.collectAsState()
    val titles by vm.titles.collectAsState()
    val loading by vm.loading.collectAsState()
    val languages by vm.languages.collectAsState()
    val genres by vm.genres.collectAsState()
    val memory = LocalFocusMemory.current
    var genreDialog by remember { mutableStateOf(false) }
    var wantGrid by remember { mutableStateOf(false) }
    val what = if (kind == Kind.MOVIE) "Movies" else "Series"

    RestoreFocus(memory) { memory.focus("cat:${category ?: "all"}") }
    // After a category is picked with OK, focus moves to its first poster once it has loaded.
    LaunchedEffect(wantGrid, loading, titles) {
        if (wantGrid && !loading) {
            awaitFrame()
            if (titles.isNotEmpty()) memory.focus(firstCardKey(titles))
            wantGrid = false
        }
    }

    Row(Modifier.fillMaxSize().padding(start = Dimens.SidebarCollapsed + 20.dp, top = 26.dp)) {
        // Categories.
        Column(Modifier.width(206.dp).fillMaxHeight()) {
            Text(what, style = MaterialTheme.typography.headlineLarge, color = AkashColors.TextPrimary, modifier = Modifier.padding(start = 16.dp))
            Spacer(Modifier.height(14.dp))
            CompositionLocalProvider(LocalBringIntoViewSpec provides GentleSpec) {
                LazyColumn(state = vm.categoryList, contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    item(key = "all") {
                        ListRow(
                            label = "All ${what.lowercase()}",
                            selected = category == null,
                            onClick = { vm.selectCategory(null); wantGrid = true },
                            onFocus = { vm.focusCategory(null) },
                            modifier = Modifier.focusKey("cat:all"),
                        )
                    }
                    items(cats, key = { it.key }) { c ->
                        ListRow(
                            label = cleanCategoryName(c.name),
                            selected = category == c.providerId,
                            onClick = { vm.selectCategory(c.providerId); wantGrid = true },
                            onFocus = { vm.focusCategory(c.providerId) },
                            modifier = Modifier.focusKey("cat:${c.providerId}"),
                        )
                    }
                }
            }
        }
        Spacer(Modifier.width(18.dp))
        // Sort, filters and the poster grid.
        Column(Modifier.weight(1f).fillMaxHeight()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(start = 4.dp, end = 30.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                item(key = "sort") {
                    TvChip("Sort: ${sort.label}", selected = false, onClick = {
                        vm.sort.value = SortBy.entries[(sort.ordinal + 1) % SortBy.entries.size]
                    }, modifier = Modifier.focusKey("f:sort"))
                }
                item(key = "unwatched") {
                    TvChip("Unwatched", selected = filters.unwatched, onClick = {
                        vm.filters.value = filters.copy(unwatched = !filters.unwatched)
                    }, modifier = Modifier.focusKey("f:unwatched"))
                }
                if (kind == Kind.MOVIE) item(key = "4k") {
                    TvChip("4K", selected = filters.only4k, onClick = {
                        vm.filters.value = filters.copy(only4k = !filters.only4k)
                    }, modifier = Modifier.focusKey("f:4k"))
                }
                item(key = "lang") {
                    val label = filters.language?.let { Versions.languageName(it) } ?: "Any"
                    TvChip("Language: $label", selected = filters.language != null, onClick = {
                        val opts = listOf<String?>(null) + languages
                        val next = opts[(opts.indexOf(filters.language) + 1) % opts.size]
                        vm.filters.value = filters.copy(language = next)
                    }, modifier = Modifier.focusKey("f:lang"))
                }
                item(key = "genre") {
                    TvChip("Genre: ${filters.genre ?: "Any"}", selected = filters.genre != null, onClick = { genreDialog = true }, modifier = Modifier.focusKey("f:genre"))
                }
            }
            Text(
                if (loading) "Loading..." else "${titles.size} ${if (titles.size == 1) "title" else "titles"}",
                style = MaterialTheme.typography.labelMedium,
                color = AkashColors.TextMuted,
                modifier = Modifier.padding(start = 8.dp, top = 4.dp, bottom = 2.dp),
            )
            if (!loading && titles.isEmpty()) {
                EmptyMessage("Nothing here", "Try another category or clear the filters.")
            } else {
                PosterGrid(titles, vm.grid, onOpen = { nav.push(Route.Details(it.id)) })
            }
        }
    }

    if (genreDialog) {
        TvDialog(onDismiss = { genreDialog = false }, width = 420.dp) {
            Text("Genre", style = MaterialTheme.typography.headlineSmall, color = AkashColors.TextPrimary)
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.height(340.dp)) {
                item {
                    ListRow("Any genre", selected = filters.genre == null, onClick = {
                        vm.filters.value = filters.copy(genre = null); genreDialog = false
                    })
                }
                items(genres) { g ->
                    ListRow(g, selected = filters.genre == g, onClick = {
                        vm.filters.value = filters.copy(genre = g); genreDialog = false
                    })
                }
            }
        }
    }
}

fun firstCardKey(list: List<TitleEntity>): String = "t:${list.firstOrNull()?.id ?: 0}"

/** Poster grid shared by Movies, Series, My List and the person page. */
@Composable
fun PosterGrid(
    titles: List<TitleEntity>,
    state: LazyGridState,
    onOpen: (TitleEntity) -> Unit,
    modifier: Modifier = Modifier,
    columns: Int = 5,
    cardW: androidx.compose.ui.unit.Dp = 106.dp,
    cardH: androidx.compose.ui.unit.Dp = 159.dp,
    noteOf: (TitleEntity) -> String? = { null },
) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides GentleSpec) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            state = state,
            modifier = modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 8.dp, end = 30.dp, top = 12.dp, bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            items(titles, key = { it.id }, contentType = { 0 }) { t ->
                Box(contentAlignment = Alignment.TopCenter) {
                    PosterCard(
                        title = t,
                        width = cardW,
                        height = cardH,
                        showName = true,
                        note = noteOf(t),
                        onClick = { onOpen(t) },
                        modifier = Modifier.focusKey("t:${t.id}"),
                    )
                }
            }
        }
    }
}
