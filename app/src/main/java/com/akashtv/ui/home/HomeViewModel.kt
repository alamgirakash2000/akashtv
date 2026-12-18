package com.akashtv.ui.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.akashtv.AppGraph
import com.akashtv.data.ContinueItem
import com.akashtv.data.HomeRow
import com.akashtv.data.LiveCard
import com.akashtv.data.db.TitleEntity
import com.akashtv.ui.common.throttleLatest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the hero can show: a title (from any title row or Continue Watching) or a live channel. */
sealed interface HeroItem {
    val key: String

    data class Title(val title: TitleEntity, val continueItem: ContinueItem? = null) : HeroItem {
        override val key get() = "t:${title.id}"
    }

    data class Channel(val card: LiveCard) : HeroItem {
        override val key get() = "c:${card.channel.streamId}"
    }
}

class HomeViewModel(private val graph: AppGraph) : ViewModel() {
    /** Null until the first rows arrive. Room fires on every enrichment write, so rows are throttled. */
    val rows: StateFlow<List<HomeRow>?> = graph.library.homeRows()
        .throttleLatest(2000)
        .onEach { refreshHero(it) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val hero = HeroController<HeroItem>(viewModelScope, keyOf = { it.key })

    val column = LazyListState()
    private val rowStates = HashMap<String, LazyListState>()
    fun rowState(key: String): LazyListState = rowStates.getOrPut(key) { LazyListState() }

    init {
        viewModelScope.launch {
            graph.users.currentPrefs.collect { hero.trailersAllowed = it.trailerPreviews }
        }
    }

    /** Keeps the hero in step with new data for the same title, for example new TMDB art. */
    private fun refreshHero(rows: List<HomeRow>) {
        val h = hero.hero.value ?: return
        val fresh: HeroItem? = when (h) {
            is HeroItem.Title -> rows.firstNotNullOfOrNull { r ->
                when (r) {
                    is HomeRow.Titles -> r.items.firstOrNull { it.id == h.title.id }?.let { HeroItem.Title(it) }
                    is HomeRow.Continue -> r.items.firstOrNull { it.title.id == h.title.id }?.let { HeroItem.Title(it.title, it) }
                    else -> null
                }
            }
            is HeroItem.Channel -> rows.firstNotNullOfOrNull { r ->
                (r as? HomeRow.Live)?.items?.firstOrNull { it.channel.streamId == h.card.channel.streamId }?.let { HeroItem.Channel(it) }
            }
        }
        if (fresh != null) viewModelScope.launch(Dispatchers.Main) { hero.refresh(fresh) }
    }
}
