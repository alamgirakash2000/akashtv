package com.akashtv.ui.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import com.akashtv.AppGraph
import com.akashtv.data.db.PersonEntity
import com.akashtv.data.db.TitleEntity
import com.akashtv.graph
import com.akashtv.ui.browse.PosterGrid
import com.akashtv.ui.browse.firstCardKey
import com.akashtv.ui.common.EmptyMessage
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.NamePlaceholder
import com.akashtv.ui.common.RestoreFocus
import com.akashtv.ui.common.refreshTitlesOnEnrich
import com.akashtv.ui.images.Images
import com.akashtv.ui.nav.Navigator
import com.akashtv.ui.nav.Route
import com.akashtv.ui.theme.AkashColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class PersonViewModel(graph: AppGraph, personId: Long) : ViewModel() {
    val person = MutableStateFlow<PersonEntity?>(null)
    val titles = MutableStateFlow<List<TitleEntity>>(emptyList())
    val loaded = MutableStateFlow(false)
    val grid = LazyGridState()

    init {
        viewModelScope.launch {
            person.value = graph.library.person(personId)
            titles.value = graph.library.titlesOfPerson(personId)
            loaded.value = true
        }
        refreshTitlesOnEnrich(graph, viewModelScope, titles)
    }
}

/** Everything in the library with one actor or director. */
@Composable
fun PersonScreen(personId: Long, name: String, nav: Navigator) {
    val graph = LocalContext.current.graph
    val vm: PersonViewModel = viewModel { PersonViewModel(graph, personId) }
    val person by vm.person.collectAsState()
    val titles by vm.titles.collectAsState()
    val loaded by vm.loaded.collectAsState()
    val memory = LocalFocusMemory.current

    if (titles.isNotEmpty()) RestoreFocus(memory) { memory.focus(firstCardKey(titles)) }

    Box(Modifier.fillMaxSize().background(AkashColors.Background)) {
        Column(Modifier.fillMaxSize().padding(start = 56.dp, top = 30.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(84.dp).clip(CircleShape)) {
                    NamePlaceholder(name.split(' ').mapNotNull { it.firstOrNull()?.toString() }.take(2).joinToString(""))
                    Images.profile(person?.profile)?.let {
                        AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                Spacer(Modifier.width(20.dp))
                Column {
                    Text(name, style = MaterialTheme.typography.headlineLarge, color = AkashColors.TextPrimary)
                    Text(
                        if (loaded) "${titles.size} ${if (titles.size == 1) "title" else "titles"} in your library" else " ",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AkashColors.TextMuted,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            if (loaded && titles.isEmpty()) {
                EmptyMessage("Nothing from $name in the library yet")
            } else {
                PosterGrid(titles, vm.grid, onOpen = { nav.push(Route.Details(it.id)) }, columns = 7, cardW = 106.dp, cardH = 159.dp)
            }
        }
    }
}
