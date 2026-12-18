package com.akashtv.player.logic

import com.akashtv.player.PlayRequest
import com.akashtv.player.ResumePoint

/** Where playback starts. Either ask the viewer, or start at a fixed spot. */
sealed interface StartDecision {
    data class Ask(val resumeAtMs: Long) : StartDecision
    data class At(val positionMs: Long) : StartDecision
}

object ResumeRules {
    /** Less than this is not worth a resume question. */
    const val MIN_RESUME_MS = 30_000L

    /** Past this share of the runtime a title counts as finished. */
    const val FINISHED_FRACTION = 0.92

    private const val EXACT_AGE_MS = 60_000L
    private const val LONG_AGE_MS = 3L * 24 * 60 * 60 * 1000
    private const val SHORT_BACK_MS = 3_000L
    private const val LONG_BACK_MS = 10_000L

    fun isFinished(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= durationMs * FINISHED_FRACTION

    /** A saved point is worth resuming when it is past 30 s and the title is not finished. */
    fun worthResuming(point: ResumePoint?): Boolean =
        point != null && point.positionMs > MIN_RESUME_MS && !isFinished(point.positionMs, point.durationMs)

    /**
     * How far to step back. Saved less than a minute ago resumes exactly. Saved three or more
     * days ago steps back 10 s so the story comes back. Anything in between steps back 3 s.
     */
    fun backOffMs(ageMs: Long): Long = when {
        ageMs < EXACT_AGE_MS -> 0
        ageMs >= LONG_AGE_MS -> LONG_BACK_MS
        else -> SHORT_BACK_MS
    }

    fun resumeAt(point: ResumePoint, nowMs: Long): Long =
        (point.positionMs - backOffMs(nowMs - point.updatedAtMs)).coerceAtLeast(0)

    /** Turns the request start value and the saved point into a decision. */
    fun decide(startPositionMs: Long, point: ResumePoint?, nowMs: Long): StartDecision = when {
        startPositionMs == PlayRequest.START_ASK ->
            if (point != null && worthResuming(point)) StartDecision.Ask(resumeAt(point, nowMs)) else StartDecision.At(0)
        startPositionMs == PlayRequest.START_RESUME ->
            StartDecision.At(if (point != null && worthResuming(point)) resumeAt(point, nowMs) else 0)
        startPositionMs > 0 -> StartDecision.At(startPositionMs)
        else -> StartDecision.At(0)
    }
}
