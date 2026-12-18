package com.akashtv.ui.nav

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import com.akashtv.ui.common.FocusMemory

/** Every place the app can show. Top routes live in the sidebar, the others open on top. */
sealed interface Route {
    val key: String

    data object Search : Route { override val key = "search" }
    data object Home : Route { override val key = "home" }
    data object Live : Route { override val key = "live" }
    data object Movies : Route { override val key = "movies" }
    data object Series : Route { override val key = "series" }
    data object MyList : Route { override val key = "mylist" }
    data object Settings : Route { override val key = "settings" }

    data class Details(val titleId: Long) : Route { override val key get() = "details:$titleId" }
    data class Person(val personId: Long, val name: String) : Route { override val key get() = "person:$personId" }

    companion object {
        /** Sidebar order. */
        val top: List<Route> = listOf(Search, Home, Live, Movies, Series, MyList, Settings)
    }
}

/**
 * One screen on the stack. It owns its view models and its focus memory, so the screen comes
 * back exactly as it was left.
 */
class Entry(val route: Route, val id: Long) : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    val focus = FocusMemory()
    val stateKey: String get() = "${route.key}#$id"
}

/** A small back stack. Top level screens are kept alive, opened screens are dropped on Back. */
class Navigator {
    private var nextId = 1L
    private val tops = HashMap<Route, Entry>()

    var top: Route by mutableStateOf(Route.Home)
        private set
    val stack = mutableStateListOf<Entry>()

    /** Keys of screens that were removed, so their saved state can be dropped too. */
    var onRemoved: (Entry) -> Unit = {}

    val current: Entry get() = stack.lastOrNull() ?: topEntry(top)

    fun topEntry(route: Route): Entry = tops.getOrPut(route) { Entry(route, nextId++) }

    fun select(route: Route) {
        while (stack.isNotEmpty()) drop(stack.removeAt(stack.lastIndex))
        topEntry(route).focus.restorePending = true
        top = route
    }

    fun push(route: Route) {
        stack += Entry(route, nextId++)
    }

    /** Replaces the screen on top, for example after a match fix moved the title to a new id. */
    fun replace(route: Route) {
        if (stack.isNotEmpty()) drop(stack.removeAt(stack.lastIndex))
        push(route)
    }

    fun pop(): Boolean {
        if (stack.isEmpty()) return false
        drop(stack.removeAt(stack.lastIndex))
        current.focus.restorePending = true
        return true
    }

    private fun drop(e: Entry) {
        e.viewModelStore.clear()
        onRemoved(e)
    }
}
