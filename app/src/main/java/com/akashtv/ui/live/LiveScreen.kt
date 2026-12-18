package com.akashtv.ui.live

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.akashtv.AppGraph
import com.akashtv.data.LiveCard
import com.akashtv.data.db.CategoryEntity
import com.akashtv.graph
import com.akashtv.ui.browse.cleanCategoryName
import com.akashtv.ui.common.EmptyMessage
import com.akashtv.ui.common.Format
import com.akashtv.ui.common.GentleSpec
import com.akashtv.ui.common.ListRow
import com.akashtv.ui.common.ChannelLogo
import com.akashtv.ui.common.LiveBadge
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.Play
import com.akashtv.ui.common.ProgressLine
import com.akashtv.ui.common.RestoreFocus
import com.akashtv.ui.common.focusKey
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.Dimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class LiveViewModel(private val graph: AppGraph) : ViewModel() {
    val categories: StateFlow<List<CategoryEntity>> = graph.library.liveCategories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val category = MutableStateFlow<String?>(null)
    val cards = MutableStateFlow<List<LiveCard>?>(null)
    val focused = MutableStateFlow<LiveCard?>(null)
    var lastChannel: Long? = null
        private set
    val channelList = LazyListState()
    val categoryList = LazyListState()

    init {
        viewModelScope.launch {
            lastChannel = graph.settings.lastChannel.first()
            val ch = lastChannel?.let { graph.db.catalog().channel(it) }
            category.value = ch?.categoryId ?: categories.first { it.isNotEmpty() }.first().providerId
        }
        viewModelScope.launch {
            // Now and next moves on by itself, so the list refreshes every minute.
            category.filterNotNull().collectLatest { c ->
                cards.value = null
                while (true) {
                    val list = graph.library.channels(c)
                    cards.value = graph.library.liveCards(list)
                    delay(60_000)
                }
            }
        }
    }

    fun select(c: String) {
        if (category.value == c) return
        category.value = c
        viewModelScope.launch { channelList.scrollToItem(0) }
    }
}

@Composable
fun LiveScreen(nav: com.akashtv.ui.nav.Navigator) {
    val context = LocalContext.current
    val graph = context.graph
    val vm: LiveViewModel = viewModel { LiveViewModel(graph) }
    val cats by vm.categories.collectAsState()
    val category by vm.category.collectAsState()
    val cards by vm.cards.collectAsState()
    val focused by vm.focused.collectAsState()
    val memory = LocalFocusMemory.current
    var previewing by remember { mutableStateOf(false) }

    val list = cards
    if (list != null) {
        RestoreFocus(memory) {
            val last = vm.lastChannel
            (last != null && memory.focus("ch:$last")) || memory.focus("ch:${list.firstOrNull()?.channel?.streamId}") || memory.focus("lc:$category")
        }
    }

    Row(Modifier.fillMaxSize().padding(start = Dimens.SidebarCollapsed + 20.dp, top = 26.dp)) {
        Column(Modifier.width(196.dp).fillMaxHeight()) {
            Text("Live TV", style = MaterialTheme.typography.headlineLarge, color = AkashColors.TextPrimary, modifier = Modifier.padding(start = 16.dp))
            Spacer(Modifier.height(14.dp))
            LazyColumn(state = vm.categoryList, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(cats, key = { it.key }) { c ->
                    ListRow(
                        label = cleanCategoryName(c.name),
                        selected = c.providerId == category,
                        onClick = { vm.select(c.providerId) },
                        onFocus = { vm.select(c.providerId) },
                        modifier = Modifier.focusKey("lc:${c.providerId}"),
                    )
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Box(Modifier.weight(1f).fillMaxHeight()) {
            when {
                list == null -> Unit
                list.isEmpty() -> EmptyMessage("No channels here")
                else -> CompositionLocalProvider(LocalBringIntoViewSpec provides GentleSpec) {
                    LazyColumn(
                        state = vm.channelList,
                        contentPadding = PaddingValues(top = 58.dp, bottom = 60.dp, end = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(list, key = { it.channel.streamId }) { c ->
                            ChannelRow(
                                card = c,
                                onClick = {
                                    Play.stopLivePreview?.invoke()
                                    Play.live(context, c.channel)
                                },
                                onFocus = { vm.focused.value = c },
                                modifier = Modifier.focusKey("ch:${c.channel.streamId}"),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.width(18.dp))
        Column(Modifier.width(320.dp).fillMaxHeight().padding(top = 58.dp, end = 28.dp)) {
            val f = focused?.takeIf { fc -> list?.any { it.channel.streamId == fc.channel.streamId } == true }
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(AkashColors.Surface)) {
                LivePreview(f?.channel, Modifier.fillMaxSize(), onShowing = { previewing = it })
                if (!previewing && f != null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        ChannelLogo(f.channel.icon, f.channel.name, Modifier.size(132.dp, 80.dp))
                    }
                }
                if (previewing) LiveBadge(Modifier.align(Alignment.TopStart).padding(8.dp))
            }
            if (f != null) {
                Spacer(Modifier.height(14.dp))
                Text(f.channel.name, style = MaterialTheme.typography.titleLarge, color = AkashColors.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(6.dp))
                val now = f.now
                if (now != null) {
                    Text(if (f.match?.live == true) f.label else now.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = AkashColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${Format.time(now.start)} to ${Format.time(now.stop)}", style = MaterialTheme.typography.labelMedium, color = AkashColors.TextMuted)
                        Spacer(Modifier.width(10.dp))
                        ProgressLine(f.progress, Modifier.width(90.dp), color = AkashColors.Live)
                    }
                    now.description?.takeIf { it.isNotBlank() }?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, style = MaterialTheme.typography.bodySmall, color = AkashColors.TextSecondary, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text("No guide information for this channel", style = MaterialTheme.typography.bodyMedium, color = AkashColors.TextMuted)
                }
                f.next?.let { n ->
                    Spacer(Modifier.height(10.dp))
                    Text("Next at ${Format.time(n.start)}", style = MaterialTheme.typography.labelMedium, color = AkashColors.TextMuted)
                    Text(n.title, style = MaterialTheme.typography.titleSmall, color = AkashColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(card: LiveCard, onClick: () -> Unit, onFocus: () -> Unit, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) onFocus()
        },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        glow = ClickableSurfaceDefaults.glow(),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0x0FFFFFFF),
            focusedContainerColor = Color.White,
            contentColor = AkashColors.TextPrimary,
            focusedContentColor = AkashColors.Navy,
        ),
    ) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                card.channel.num.takeIf { it > 0 }?.toString() ?: "",
                style = MaterialTheme.typography.labelLarge,
                color = if (focused) AkashColors.Navy.copy(alpha = 0.6f) else AkashColors.TextMuted,
                modifier = Modifier.width(34.dp),
            )
            ChannelLogo(card.channel.icon, card.channel.name, Modifier.size(58.dp, 38.dp))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(card.channel.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = card.label.ifEmpty { card.now?.title ?: "" }
                if (sub.isNotEmpty()) {
                    Text(
                        sub,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (focused) AkashColors.Navy.copy(alpha = 0.75f) else if (card.match?.live == true) AkashColors.Accent else AkashColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (card.now != null) {
                    Spacer(Modifier.height(4.dp))
                    ProgressLine(card.progress, Modifier.width(140.dp), color = AkashColors.Live, height = 2.dp)
                }
            }
            card.next?.let { n ->
                Spacer(Modifier.width(10.dp))
                Text(
                    "Next ${Format.time(n.start)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (focused) AkashColors.Navy.copy(alpha = 0.6f) else AkashColors.TextMuted,
                    maxLines = 1,
                )
            }
        }
    }
}
