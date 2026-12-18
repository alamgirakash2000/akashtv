package com.akashtv.ui.common

import com.akashtv.core.dedup.Versions
import com.akashtv.data.db.Kind
import com.akashtv.data.db.TitleEntity
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Format {
    fun runtime(min: Int?): String? = when {
        min == null || min <= 0 -> null
        min < 60 -> "${min}m"
        min % 60 == 0 -> "${min / 60}h"
        else -> "${min / 60}h ${min % 60}m"
    }

    fun seasons(n: Int?): String? = when {
        n == null || n <= 0 -> null
        n == 1 -> "1 Season"
        else -> "$n Seasons"
    }

    /** "1:02:33" or "12:30". */
    fun clock(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        val h = s / 3600
        val m = (s % 3600) / 60
        val sec = s % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec) else String.format(Locale.US, "%d:%02d", m, sec)
    }

    /** "1 h 12 min left", "25 min left" or "1 min left". */
    fun left(ms: Long): String {
        val min = ((ms + 59_999) / 60_000).coerceAtLeast(1)
        return if (min >= 60) "${min / 60} h ${min % 60} min left" else "$min min left"
    }

    fun genres(t: TitleEntity, max: Int = 3): List<String> =
        t.genres?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(max).orEmpty()

    fun cast(t: TitleEntity, max: Int = 3): List<String> =
        t.castNames?.split('|')?.map { it.trim() }?.filter { it.isNotEmpty() }?.take(max).orEmpty()

    fun language(t: TitleEntity): String? = Versions.languageName(t.originalLanguage ?: t.langHint)

    /** Year, runtime or seasons, age rating. The rating badges are drawn separately. */
    fun facts(t: TitleEntity): List<String> = listOfNotNull(
        t.year?.toString(),
        if (t.kind == Kind.SERIES) seasons(t.seasonCount) else runtime(t.runtimeMin),
        t.certification?.takeIf { it.isNotBlank() },
    )

    fun votes(n: Int?): String? = when {
        n == null || n <= 0 -> null
        n >= 1_000_000 -> String.format(Locale.US, "%.1fM", n / 1_000_000.0)
        n >= 1_000 -> "${n / 1000}K"
        else -> n.toString()
    }

    private val hm = ThreadLocal.withInitial { SimpleDateFormat("h:mm a", Locale.US) }
    fun time(ms: Long): String = hm.get()!!.format(Date(ms))
}

/**
 * Lets the first value through at once, then at most one value per [periodMs], always the
 * latest. Room flows fire on every enrichment write, and Home must not rebuild that often.
 */
fun <T> Flow<T>.throttleLatest(periodMs: Long, now: () -> Long = System::currentTimeMillis): Flow<T> = channelFlow {
    val lock = Mutex()
    var latest: Any? = UNSET
    var lastSent = Long.MIN_VALUE / 4
    var waiting = false
    collect { value ->
        lock.withLock {
            val t = now()
            if (!waiting && t - lastSent >= periodMs) {
                lastSent = t
                send(value)
            } else {
                latest = value
                if (!waiting) {
                    waiting = true
                    val wait = (periodMs - (t - lastSent)).coerceAtLeast(0)
                    launch {
                        delay(wait)
                        lock.withLock {
                            @Suppress("UNCHECKED_CAST")
                            val v = latest as T
                            latest = UNSET
                            waiting = false
                            lastSent = now()
                            send(v)
                        }
                    }
                }
            }
        }
    }
}

private object UNSET
