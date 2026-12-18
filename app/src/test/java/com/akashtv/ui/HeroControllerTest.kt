package com.akashtv.ui

import com.akashtv.ui.home.HeroController
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroControllerTest {

    @Test
    fun firstItemShowsAtOnce() = runTest {
        val c = HeroController<String>(backgroundScope, keyOf = { it }, debounceMs = 200, trailerDelayMs = 2500)
        c.focus("a")
        assertEquals("a", c.hero.value)
    }

    @Test
    fun fastScrollingOnlyShowsWhereFocusStops() = runTest {
        val c = HeroController<String>(backgroundScope, keyOf = { it }, debounceMs = 200, trailerDelayMs = 2500)
        c.focus("a")
        c.focus("b")
        advanceTimeBy(100)
        c.focus("c")
        advanceTimeBy(100)
        c.focus("d")
        advanceTimeBy(150)
        runCurrent()
        assertEquals("a", c.hero.value)
        advanceTimeBy(60)
        runCurrent()
        assertEquals("d", c.hero.value)
    }

    @Test
    fun goingBackToTheShownItemCancelsTheSwap() = runTest {
        val c = HeroController<String>(backgroundScope, keyOf = { it }, debounceMs = 200, trailerDelayMs = 2500)
        c.focus("a")
        c.focus("b")
        advanceTimeBy(50)
        c.focus("a")
        advanceTimeBy(500)
        runCurrent()
        assertEquals("a", c.hero.value)
    }

    @Test
    fun trailerStartsAfterTheWaitAndStopsOnAnyKey() = runTest {
        val c = HeroController<String>(backgroundScope, keyOf = { it }, debounceMs = 200, trailerDelayMs = 2500)
        c.focus("a")
        advanceTimeBy(2400)
        runCurrent()
        assertFalse(c.trailerActive.value)
        advanceTimeBy(200)
        runCurrent()
        assertTrue(c.trailerActive.value)

        c.keyPressed()
        assertFalse(c.trailerActive.value)
        advanceTimeBy(2600)
        runCurrent()
        assertTrue(c.trailerActive.value)
    }

    @Test
    fun movingToAnotherTitleStopsTheTrailerAndWaitsAgain() = runTest {
        val c = HeroController<String>(backgroundScope, keyOf = { it }, debounceMs = 200, trailerDelayMs = 2500)
        c.focus("a")
        advanceTimeBy(2600)
        runCurrent()
        assertTrue(c.trailerActive.value)
        c.focus("b")
        assertFalse(c.trailerActive.value)
        advanceTimeBy(200 + 2400)
        runCurrent()
        assertFalse(c.trailerActive.value)
        advanceTimeBy(200)
        runCurrent()
        assertTrue(c.trailerActive.value)
        assertEquals("b", c.hero.value)
    }

    @Test
    fun trailerNeverStartsWhenPreviewsAreOff() = runTest {
        val c = HeroController<String>(backgroundScope, keyOf = { it }, debounceMs = 200, trailerDelayMs = 2500)
        c.trailersAllowed = false
        c.focus("a")
        advanceTimeBy(10_000)
        runCurrent()
        assertFalse(c.trailerActive.value)
    }

    @Test
    fun trailerStopsWhileThePlayerIsOpen() = runTest {
        val c = HeroController<String>(backgroundScope, keyOf = { it }, debounceMs = 200, trailerDelayMs = 2500)
        c.focus("a")
        advanceTimeBy(3000)
        runCurrent()
        assertTrue(c.trailerActive.value)
        c.paused = true
        assertFalse(c.trailerActive.value)
        advanceTimeBy(10_000)
        runCurrent()
        assertFalse(c.trailerActive.value)
        c.paused = false
        advanceTimeBy(2600)
        runCurrent()
        assertTrue(c.trailerActive.value)
    }

    @Test
    fun freshDataForTheSameItemDoesNotRestartTheTrailer() = runTest {
        data class Item(val id: String, val art: String?)
        val c = HeroController<Item>(backgroundScope, keyOf = { it.id }, debounceMs = 200, trailerDelayMs = 2500)
        c.focus(Item("a", null))
        advanceTimeBy(3000)
        runCurrent()
        assertTrue(c.trailerActive.value)
        c.refresh(Item("a", "poster.jpg"))
        assertEquals("poster.jpg", c.hero.value?.art)
        assertTrue(c.trailerActive.value)
        c.refresh(Item("b", "other.jpg"))
        assertEquals("a", c.hero.value?.id)
    }
}
