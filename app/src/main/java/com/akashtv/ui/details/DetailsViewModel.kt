package com.akashtv.ui.details

import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akashtv.AppGraph
import com.akashtv.data.ProfilePrefs
import com.akashtv.data.TitleDetails
import com.akashtv.data.db.CandidateEntity
import com.akashtv.data.db.EnrichState
import com.akashtv.data.db.EpisodeEntity
import com.akashtv.data.db.Kind
import com.akashtv.data.db.TitleEntity
import com.akashtv.data.db.TitleStateEntity
import com.akashtv.data.db.WatchEntity
import com.akashtv.data.enrich.EnrichmentQueue
import com.akashtv.ui.home.HeroController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.akashtv.data.Filters
import com.akashtv.data.SortBy

class DetailsViewModel(private val graph: AppGraph, val titleId: Long) : ViewModel() {
    private val openedAt = SystemClock.uptimeMillis()
    private var logged = false

    val title: StateFlow<TitleEntity?> = graph.library.titleFlow(titleId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val extra = MutableStateFlow<TitleDetails?>(null)
    val episodes: StateFlow<List<EpisodeEntity>> = graph.library.episodesFlow(titleId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val watches: StateFlow<List<WatchEntity>> = graph.users.watchesOf(titleId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val state: StateFlow<TitleStateEntity?> = graph.users.state(titleId).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val prefs: StateFlow<ProfilePrefs> = graph.users.currentPrefs.stateIn(viewModelScope, SharingStarted.Eagerly, ProfilePrefs())
    val episodesLoading = MutableStateFlow(false)

    /** Chosen season tab. Null until the next episode is known. */
    val season = MutableStateFlow<Int?>(null)
    val message = MutableStateFlow<String?>(null)

    val column = LazyListState()
    val seasonRow = LazyListState()
    val episodeRow = LazyListState()
    val castRow = LazyListState()
    val moreRow = LazyListState()

    /** Same trailer timing as the Home hero, with one item. */
    val trailer = HeroController<Long>(viewModelScope, keyOf = { it.toString() })

    init {
        viewModelScope.launch {
            title.filterNotNull().distinctUntilChangedBy { it.enrichedAt }.collect { t ->
                extra.value = withContext(Dispatchers.Default) {
                    val d = graph.library.details(titleId)
                    if (d != null && d.moreLikeThis.isEmpty()) d.copy(moreLikeThis = similarInLibrary(d.title)) else d
                }
                if (t.enrichState == EnrichState.PENDING) {
                    graph.enrichQueue.enqueue(listOf(titleId), EnrichmentQueue.Priority.VISIBLE)
                }
                com.akashtv.trailer.Trailers.prefetch(t.trailerKey)
                if (!logged) {
                    logged = true
                    Log.i("AkashPerf", "details data ready ${SystemClock.uptimeMillis() - openedAt}ms")
                }
            }
        }
        viewModelScope.launch {
            graph.users.currentPrefs.collect { trailer.trailersAllowed = it.trailerPreviews }
        }
        trailer.focus(titleId)
        viewModelScope.launch {
            val t = graph.db.titles().get(titleId) ?: return@launch
            if (t.kind == Kind.SERIES) {
                episodesLoading.value = true
                // Runs on the app scope so leaving the page does not cut the fetch in half.
                graph.scope.launch {
                    runCatching { graph.enricher.ensureEpisodes(titleId) }
                    episodesLoading.value = false
                }
            }
        }
    }

    fun toggleList() = graph.scope.launch { graph.users.toggleList(titleId) }
    fun rate(v: Int) = graph.scope.launch { graph.users.rate(titleId, v) }
    fun setVersion(streamId: Long) = graph.scope.launch { graph.users.setVersion(titleId, streamId) }

    fun markWatched() {
        val t = title.value ?: return
        graph.scope.launch {
            graph.users.markWatched(t, episodes.value)
            graph.recs.refresh()
            message.value = "Marked as watched"
        }
    }

    fun setSpoilerFree(on: Boolean) = graph.scope.launch { graph.users.updatePrefs { it.copy(spoilerFree = on) } }

    suspend fun candidates(): List<CandidateEntity> = graph.library.candidates(titleId)

    fun logShown() {
        Log.i("AkashPerf", "details first frame ${SystemClock.uptimeMillis() - openedAt}ms")
    }

    /**
     * TMDB often lists nothing that is in the library, mostly for Bangla titles. Then More Like
     * This shows the best rated titles in the same language and main genre, or the same language
     * alone when that gives too few.
     */
    private suspend fun similarInLibrary(t: TitleEntity): List<TitleEntity> {
        val lang = t.originalLanguage ?: t.langHint ?: return emptyList()
        val genre = t.genres?.split('|')?.firstOrNull { it.isNotBlank() }
        fun pick(list: List<TitleEntity>) = list.filter { it.id != t.id }.take(20)
        val both = if (genre != null) pick(graph.library.browse(t.kind, null, SortBy.IMDB, Filters(language = lang, genre = genre))) else emptyList()
        if (both.size >= 4) return both
        return pick(graph.library.browse(t.kind, null, SortBy.IMDB, Filters(language = lang)))
    }
}
