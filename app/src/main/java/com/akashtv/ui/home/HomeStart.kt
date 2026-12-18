package com.akashtv.ui.home

import com.akashtv.data.HomeRow
import com.akashtv.data.HomeRowIds

/** Where Home puts the focus when it opens. */
object HomeStart {
    /**
     * Continue Watching when it has anything, so Home opens on the last thing watched. Else the
     * first Top Picks title, else the first row of titles. Never a row of TV channels.
     */
    fun rowIndex(rows: List<HomeRow>): Int? {
        if (rows.isEmpty()) return null
        rows.indexOfFirst { it is HomeRow.Continue && it.items.isNotEmpty() }.takeIf { it >= 0 }?.let { return it }
        rows.indexOfFirst { it.key == HomeRowIds.TOP_PICKS && it is HomeRow.Titles && it.items.isNotEmpty() }.takeIf { it >= 0 }?.let { return it }
        rows.indexOfFirst { it is HomeRow.Titles && it.items.isNotEmpty() }.takeIf { it >= 0 }?.let { return it }
        return rows.indexOfFirst { it !is HomeRow.Live }.takeIf { it >= 0 }
    }
}
