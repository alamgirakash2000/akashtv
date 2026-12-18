package com.akashtv.ui.settings

import com.akashtv.data.HomeLayout

/** Editing the Home row order and visibility from Settings. */
object HomeOrder {
    /** Moves a row up (negative) or down (positive). Rows at the edge stay where they are. */
    fun move(layout: HomeLayout, id: String, delta: Int): HomeLayout {
        val list = layout.order.toMutableList()
        val from = list.indexOf(id)
        if (from < 0) return layout
        val to = (from + delta).coerceIn(0, list.lastIndex)
        if (to == from) return layout
        list.removeAt(from)
        list.add(to, id)
        return layout.copy(order = list)
    }

    fun toggle(layout: HomeLayout, id: String): HomeLayout =
        layout.copy(hidden = if (id in layout.hidden) layout.hidden - id else layout.hidden + id)

    fun reset(): HomeLayout = HomeLayout()
}
