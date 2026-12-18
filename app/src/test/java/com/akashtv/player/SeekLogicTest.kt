package com.akashtv.player

import com.akashtv.player.logic.PressClassifier
import com.akashtv.player.logic.PressKind
import com.akashtv.player.logic.ScrubMath
import com.akashtv.player.logic.SeekTiming
import com.akashtv.player.logic.TapSeekStacker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SeekLogicTest {

    @Test
    fun oneTapSeeksTenSecondsOnceTheWindowPasses() {
        val s = TapSeekStacker()
        assertNull(s.tap(1, 1_000))
        assertEquals("10", s.label())
        assertNull(s.due(1_799))
        assertEquals(10_000L, s.due(1_800))
        assertNull(s.due(5_000))
    }

    @Test
    fun quickTapsStackAndSeekOnlyOnceAtTheEnd() {
        val s = TapSeekStacker()
        val seeks = mutableListOf<Long>()
        var now = 0L
        repeat(3) {
            s.tap(1, now)?.let(seeks::add)
            s.due(now)?.let(seeks::add)
            now += 500
            s.due(now)?.let(seeks::add)
        }
        assertEquals("+30", s.label())
        assertEquals(emptyList<Long>(), seeks)
        // 800 ms after the last tap the whole stack lands as one jump.
        s.due(1_000 + 800)?.let(seeks::add)
        assertEquals(listOf(30_000L), seeks)
    }

    @Test
    fun labelsGrowTenTwentyThirty() {
        val s = TapSeekStacker()
        s.tap(1, 0)
        assertEquals("10", s.label())
        s.tap(1, 100)
        assertEquals("+20", s.label())
        s.tap(1, 200)
        assertEquals("+30", s.label())
        val back = TapSeekStacker()
        back.tap(-1, 0)
        back.tap(-1, 100)
        assertEquals("−20", back.label())
        assertEquals(-20_000L, back.flush())
    }

    @Test
    fun tapsFurtherApartThanTheWindowDoNotStack() {
        val s = TapSeekStacker()
        s.tap(1, 0)
        assertEquals(10_000L, s.due(800))
        s.tap(1, 900)
        assertEquals("10", s.label())
        assertEquals(10_000L, s.due(1_700))
    }

    @Test
    fun changingDirectionLandsTheOldStackFirst() {
        val s = TapSeekStacker()
        s.tap(1, 0)
        s.tap(1, 100)
        assertEquals(20_000L, s.tap(-1, 200))
        assertEquals("10", s.label())
        assertEquals(-10_000L, s.due(1_000))
    }

    @Test
    fun tapOrHoldUsesTimeAndRepeatCount() {
        assertEquals(PressKind.TAP, PressClassifier.classify(1_000, 1_120, 0))
        assertEquals(PressKind.TAP, PressClassifier.classify(1_000, 1_349, 0))
        assertEquals(PressKind.HOLD, PressClassifier.classify(1_000, 1_350, 0))
        // The remote sends repeats only while a key is held.
        assertEquals(PressKind.HOLD, PressClassifier.classify(1_000, 1_050, 1))
    }

    @Test
    fun scrubSpeedStepsUpWhileHeld() {
        val steps = listOf(0L, 999L, 1_000L, 2_500L, 3_000L, 4_000L, 5_000L, 60_000L).map { ScrubMath.speedAt(it) }
        assertEquals(listOf(2, 2, 4, 8, 16, 32, 64, 64), steps)
    }

    @Test
    fun scrubOffsetAddsUpEachSpeedStep() {
        val unit = SeekTiming.SCRUB_SECONDS_PER_UNIT
        assertEquals(0L, ScrubMath.offsetAt(0))
        assertEquals(2 * unit * 500, ScrubMath.offsetAt(500))
        assertEquals((2 + 4 + 8) * unit * 1_000, ScrubMath.offsetAt(3_000))
        // After the last step the speed stays at 64x.
        val six = (2 + 4 + 8 + 16 + 32 + 64) * unit * 1_000
        assertEquals(six, ScrubMath.offsetAt(6_000))
        assertEquals(six + 64 * unit * 2_000, ScrubMath.offsetAt(8_000))
    }

    @Test
    fun scrubTargetMovesBothWaysAndStaysInsideTheTitle() {
        val hour = 3_600_000L
        assertEquals(10 * 60_000L + 70_000L, ScrubMath.target(10 * 60_000L, 1, 3_000, hour))
        assertEquals(10 * 60_000L - 70_000L, ScrubMath.target(10 * 60_000L, -1, 3_000, hour))
        assertEquals(0L, ScrubMath.target(20_000, -1, 10_000, hour))
        assertEquals(hour - 1_000, ScrubMath.target(hour - 5_000, 1, 10_000, hour))
    }
}
