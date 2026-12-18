package com.akashtv.ui.home

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Decides what the hero shows and when the trailer may start.
 *
 * Focus changes are debounced, so fast scrolling through a row does not swap the backdrop on
 * every card. The first item shows at once. After [trailerDelayMs] on one hero item with no key
 * press, [trailerActive] turns on. Any key press turns it off and starts the wait again.
 */
class HeroController<T : Any>(
    private val scope: CoroutineScope,
    private val keyOf: (T) -> String,
    private val debounceMs: Long = 220,
    private val trailerDelayMs: Long = 2500,
) {
    private val _hero = MutableStateFlow<T?>(null)
    val hero: StateFlow<T?> = _hero

    private val _trailerActive = MutableStateFlow(false)
    val trailerActive: StateFlow<Boolean> = _trailerActive

    private var pendingKey: String? = null
    private var debounceJob: Job? = null
    private var trailerJob: Job? = null

    /** False when the profile turned trailer previews off. */
    var trailersAllowed: Boolean = true
        set(value) {
            field = value
            restartTrailerWait()
        }

    /** True while the screen is hidden or the player is open. */
    var paused: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            restartTrailerWait()
        }

    fun focus(item: T) {
        val key = keyOf(item)
        val current = _hero.value
        if (current == null) {
            pendingKey = key
            show(item)
            return
        }
        if (key == pendingKey) return
        pendingKey = key
        debounceJob?.cancel()
        if (key == keyOf(current)) {
            // Back on the item that is already shown: nothing to swap.
            return
        }
        _trailerActive.value = false
        trailerJob?.cancel()
        debounceJob = scope.launch {
            delay(debounceMs)
            show(item)
        }
    }

    /** Fresh data for the item on screen, for example when TMDB art arrives. No restart. */
    fun refresh(item: T) {
        val current = _hero.value ?: return
        if (keyOf(current) == keyOf(item) && current != item) _hero.value = item
    }

    fun keyPressed() {
        restartTrailerWait()
    }

    private fun show(item: T) {
        _hero.value = item
        restartTrailerWait()
    }

    private fun restartTrailerWait() {
        trailerJob?.cancel()
        _trailerActive.value = false
        if (!trailersAllowed || paused || _hero.value == null) return
        trailerJob = scope.launch {
            delay(trailerDelayMs)
            _trailerActive.value = true
        }
    }
}
