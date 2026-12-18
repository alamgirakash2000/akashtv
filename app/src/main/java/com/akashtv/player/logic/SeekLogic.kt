package com.akashtv.player.logic

/** Numbers that shape how seeking feels. Kept in one place so the tests and the player agree. */
object SeekTiming {
    /** One tap moves this far. */
    const val TAP_STEP_MS = 10_000L

    /** Taps closer together than this stack into one jump. */
    const val STACK_WINDOW_MS = 800L

    /** A press held at least this long is a hold, not a tap. */
    const val HOLD_THRESHOLD_MS = 350L

    /** How long each scrub speed lasts before it steps up. */
    const val SCRUB_STEP_MS = 1_000L

    /** Speed labels shown while scrubbing. */
    val SCRUB_SPEEDS = intArrayOf(2, 4, 8, 16, 32, 64)

    /**
     * Video time moved per real second for each unit of speed. With 5, "2x" moves 10 s of video per
     * second and "64x" moves 5 min 20 s per second, so a full film is reachable in about 20 s.
     */
    const val SCRUB_SECONDS_PER_UNIT = 5L
}

enum class PressKind { TAP, HOLD }

/** Tells a tap from a hold using the key event timing and the key repeat count. */
object PressClassifier {
    fun classify(downTimeMs: Long, nowMs: Long, repeatCount: Int): PressKind =
        if (repeatCount > 0 || nowMs - downTimeMs >= SeekTiming.HOLD_THRESHOLD_MS) PressKind.HOLD else PressKind.TAP
}

/**
 * Stacks quick taps. Each tap adds 10 s in its direction. The jump happens once, when no tap came
 * for [windowMs]. A tap in the other direction ends the current stack right away.
 */
class TapSeekStacker(
    private val windowMs: Long = SeekTiming.STACK_WINDOW_MS,
    private val stepMs: Long = SeekTiming.TAP_STEP_MS,
) {
    /** -1 back, +1 forward, 0 when nothing is pending. */
    var direction: Int = 0
        private set

    /** Taps in the current stack. */
    var count: Int = 0
        private set

    private var lastTapAt = 0L

    val pendingDeltaMs: Long get() = direction * count * stepMs

    /**
     * Registers a tap. Returns a delta that must be applied now, which only happens when the
     * direction changed while an older stack was still waiting. Otherwise returns null.
     */
    fun tap(dir: Int, nowMs: Long): Long? {
        require(dir == 1 || dir == -1)
        var flushed: Long? = null
        if (count > 0 && dir != direction) flushed = take()
        direction = dir
        count += 1
        lastTapAt = nowMs
        return flushed
    }

    /** The stacked delta once the window has passed, or null if still waiting or empty. */
    fun due(nowMs: Long): Long? =
        if (count > 0 && nowMs - lastTapAt >= windowMs) take() else null

    /** Applies whatever is pending right now, for example when the player is closing. */
    fun flush(): Long? = if (count > 0) take() else null

    /** "10" for one tap, then "+20", "+30" forward or "−20", "−30" back. */
    fun label(): String = labelFor(direction, count, stepMs)

    private fun take(): Long {
        val d = pendingDeltaMs
        direction = 0
        count = 0
        return d
    }

    companion object {
        fun labelFor(direction: Int, count: Int, stepMs: Long = SeekTiming.TAP_STEP_MS): String {
            if (count <= 0) return ""
            val secs = count * stepMs / 1000
            if (count == 1) return secs.toString()
            return (if (direction < 0) "−" else "+") + secs
        }
    }
}

/** Hold to scrub. The target moves faster the longer the key is held. */
object ScrubMath {

    /** Speed label for how long the key has been held since scrubbing began. */
    fun speedAt(heldMs: Long): Int {
        val step = (heldMs.coerceAtLeast(0) / SeekTiming.SCRUB_STEP_MS).toInt()
        return SeekTiming.SCRUB_SPEEDS[step.coerceAtMost(SeekTiming.SCRUB_SPEEDS.size - 1)]
    }

    /** Total video time moved after holding for [heldMs]. */
    fun offsetAt(heldMs: Long): Long {
        var left = heldMs.coerceAtLeast(0)
        var total = 0L
        for ((i, speed) in SeekTiming.SCRUB_SPEEDS.withIndex()) {
            val last = i == SeekTiming.SCRUB_SPEEDS.size - 1
            val part = if (last) left else minOf(left, SeekTiming.SCRUB_STEP_MS)
            total += part * speed * SeekTiming.SCRUB_SECONDS_PER_UNIT
            left -= part
            if (left <= 0) break
        }
        return total
    }

    /** Target position, kept inside the title. [durationMs] of 0 or less means unknown. */
    fun target(startMs: Long, direction: Int, heldMs: Long, durationMs: Long): Long {
        val raw = startMs + direction * offsetAt(heldMs)
        val max = if (durationMs > 0) (durationMs - 1_000).coerceAtLeast(0) else Long.MAX_VALUE
        return raw.coerceIn(0, max)
    }
}
