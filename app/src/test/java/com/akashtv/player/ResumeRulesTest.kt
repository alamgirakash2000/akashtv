package com.akashtv.player

import com.akashtv.player.logic.ResumeRules
import com.akashtv.player.logic.StartDecision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeRulesTest {

    private val minute = 60_000L
    private val day = 24 * 60 * minute
    private val now = 1_800_000_000_000L

    private fun point(pos: Long, dur: Long = 2 * 3_600_000L, ageMs: Long = 0) = ResumePoint(pos, dur, now - ageMs)

    @Test
    fun shortBreakResumesExactly() {
        assertEquals(0L, ResumeRules.backOffMs(0))
        assertEquals(0L, ResumeRules.backOffMs(59_999))
        assertEquals(3_723_000L, ResumeRules.resumeAt(point(3_723_000, ageMs = 30_000), now))
    }

    @Test
    fun normalBreakStepsBackThreeSeconds() {
        assertEquals(3_000L, ResumeRules.backOffMs(minute))
        assertEquals(3_000L, ResumeRules.backOffMs(2 * day))
        assertEquals(3_720_000L, ResumeRules.resumeAt(point(3_723_000, ageMs = 5 * minute), now))
    }

    @Test
    fun longBreakStepsBackTenSeconds() {
        assertEquals(10_000L, ResumeRules.backOffMs(3 * day))
        assertEquals(10_000L, ResumeRules.backOffMs(40 * day))
        assertEquals(3_713_000L, ResumeRules.resumeAt(point(3_723_000, ageMs = 4 * day), now))
    }

    @Test
    fun neverResumesBeforeZero() {
        assertEquals(0L, ResumeRules.resumeAt(point(5_000, ageMs = 5 * day), now))
    }

    @Test
    fun ninetyTwoPercentCountsAsFinished() {
        assertFalse(ResumeRules.isFinished(91_999, 100_000))
        assertTrue(ResumeRules.isFinished(92_000, 100_000))
        assertFalse(ResumeRules.isFinished(50_000, 0))
    }

    @Test
    fun onlyRealProgressIsWorthAResume() {
        assertFalse(ResumeRules.worthResuming(null))
        assertFalse(ResumeRules.worthResuming(point(30_000)))
        assertTrue(ResumeRules.worthResuming(point(30_001)))
        assertFalse(ResumeRules.worthResuming(point(95_000, dur = 100_000)))
    }

    @Test
    fun askShowsTheDialogOnlyWithSavedProgress() {
        val saved = point(3_753_000, ageMs = 2 * minute)
        assertEquals(StartDecision.Ask(3_750_000), ResumeRules.decide(PlayRequest.START_ASK, saved, now))
        assertEquals(StartDecision.At(0), ResumeRules.decide(PlayRequest.START_ASK, null, now))
        assertEquals(StartDecision.At(0), ResumeRules.decide(PlayRequest.START_ASK, point(10_000), now))
    }

    @Test
    fun resumeZeroAndExactPositions() {
        val saved = point(600_000, ageMs = 10_000)
        assertEquals(StartDecision.At(600_000), ResumeRules.decide(PlayRequest.START_RESUME, saved, now))
        assertEquals(StartDecision.At(0), ResumeRules.decide(PlayRequest.START_RESUME, null, now))
        assertEquals(StartDecision.At(0), ResumeRules.decide(0, saved, now))
        assertEquals(StartDecision.At(42_000), ResumeRules.decide(42_000, saved, now))
    }
}
