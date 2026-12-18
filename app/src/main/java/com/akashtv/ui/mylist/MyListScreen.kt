package com.akashtv.ui.mylist

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.akashtv.AppGraph
import com.akashtv.data.db.TitleEntity
import com.akashtv.graph
import com.akashtv.ui.browse.PosterGrid
import com.akashtv.ui.browse.firstCardKey
import com.akashtv.ui.common.EmptyMessage
import com.akashtv.ui.common.LocalFocusMemory
import com.akashtv.ui.common.RestoreFocus
import com.akashtv.ui.nav.Navigator
import com.akashtv.ui.nav.Route
import com.akashtv.ui.theme.AkashColors
import com.akashtv.ui.theme.Dimens
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

class MyListViewModel(graph: AppGraph) : ViewModel() {
    val titles: StateFlow<List<TitleEntity>?> = graph.users.myList.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val grid = LazyGridState()
}

@Composable
fun MyListScreen(nav: Navigator) {
    val graph = LocalContext.current.graph
    val vm: MyListViewModel = viewModel { MyListViewModel(graph) }
    val titles by vm.titles.collectAsState()
    val memory = LocalFocusMemory.current
    val list = titles

    if (!list.isNullOrEmpty()) RestoreFocus(memory) { memory.focus(firstCardKey(list)) }

    Column(Modifier.fillMaxSize().padding(start = Dimens.SidebarCollapsed + 36.dp, top = 26.dp)) {
        Text("My List", style = MaterialTheme.typography.headlineLarge, color = AkashColors.TextPrimary)
        Spacer(Modifier.height(6.dp))
        when {
            list == null -> Unit
            list.isEmpty() -> EmptyMessage("Your list is empty", "Add movies and series with the My List button on their page.")
            else -> PosterGrid(
                list, vm.grid, onOpen = { nav.push(Route.Details(it.id)) }, columns = 6, cardW = 112.dp, cardH = 168.dp,
                noteOf = { if (it.available) null else NOT_AVAILABLE },
            )
        }
    }
}

/** Shown on a title the provider removed. It comes back with its history when the provider adds it again. */
const val NOT_AVAILABLE = "Not available right now"
