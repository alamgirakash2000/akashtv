package com.akashtv.player.logic

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** Time labels used on the player screens. */
object TimeText {

    /** "1:02:33" when there are hours, else "42:07". Negative values show as 0:00. */
    fun clock(ms: Long): String {
        val total = (ms.coerceAtLeast(0) / 1000)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /** "+12:30" or "−1:05:00". The minus is a real minus sign so it lines up with the plus. */
    fun signed(deltaMs: Long): String {
        val sign = if (deltaMs < 0) "−" else "+"
        return sign + clock(abs(deltaMs))
    }

    /** Remaining time shown at the right end of the timeline, for example "−34:10". */
    fun remaining(positionMs: Long, durationMs: Long): String =
        "−" + clock((durationMs - positionMs).coerceAtLeast(0))

    /** Wall clock time like "11:42 PM". */
    fun wallClock(epochMs: Long): String = SimpleDateFormat("h:mm a", Locale.US).format(Date(epochMs))

    /** When the title ends if it keeps playing from here at this speed. */
    fun endsAt(nowMs: Long, positionMs: Long, durationMs: Long, speed: Float = 1f): Long {
        val left = (durationMs - positionMs).coerceAtLeast(0)
        val s = if (speed > 0f) speed else 1f
        return nowMs + (left / s).toLong()
    }
}
