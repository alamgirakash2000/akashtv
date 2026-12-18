package com.akashtv.ui.common

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.android.awaitFrame

/**
 * Remembers which item had focus on a screen, so the screen can put focus back on it when
 * the user returns (from Details, from the player, or from another sidebar page).
 */
class FocusMemory {
    var lastKey: String? = null
    /** Set when the screen is shown again and focus should go back to [lastKey]. */
    var restorePending: Boolean = true
    internal val requesters = HashMap<String, FocusRequester>()

    fun requester(key: String): FocusRequester? = requesters[key]

    /** Puts focus back on the remembered item. False when that item is not on screen. */
    fun restore(): Boolean {
        val r = lastKey?.let { requesters[it] } ?: return false
        return r.tryFocus()
    }

    fun focus(key: String): Boolean {
        val r = requesters[key] ?: return false
        return r.tryFocus()
    }
}

val LocalFocusMemory = staticCompositionLocalOf { FocusMemory() }

/** Tags a focusable item with a stable key so [FocusMemory] can find it again. */
@Composable
fun Modifier.focusKey(key: String, memory: FocusMemory = LocalFocusMemory.current, onFocused: (() -> Unit)? = null): Modifier {
    val requester = remember(key) { FocusRequester() }
    DisposableEffect(key, memory) {
        memory.requesters[key] = requester
        onDispose { if (memory.requesters[key] === requester) memory.requesters.remove(key) }
    }
    return this
        .focusRequester(requester)
        .onFocusChanged {
            if (it.isFocused) {
                memory.lastKey = key
                onFocused?.invoke()
            }
        }
}

/**
 * When a screen appears, put focus back where it was. Waits a few frames for lazy lists to
 * lay out. Falls back to [fallback] when nothing was remembered.
 */
@Composable
fun RestoreFocus(memory: FocusMemory = LocalFocusMemory.current, fallback: () -> Boolean) {
    LaunchedEffect(memory) {
        if (!memory.restorePending && memory.lastKey != null) return@LaunchedEffect
        repeat(8) {
            awaitFrame()
            if (memory.restore()) {
                memory.restorePending = false
                return@LaunchedEffect
            }
            if (memory.lastKey == null && fallback()) {
                memory.restorePending = false
                return@LaunchedEffect
            }
        }
        if (fallback()) memory.restorePending = false
    }
}

/** Moves focus here. False when the item is not on screen or focus could not move. */
fun FocusRequester.tryFocus(): Boolean = runCatching { requestFocus(FocusDirection.Enter) }.getOrDefault(false)

private val TvEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/**
 * Keeps the focused item at a fixed spot in a list, like Netflix rows. [pivot] is the gap
 * from the start of the list to the focused item.
 */
class PivotSpec(private val pivotPx: Float) : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> = tween(durationMillis = 260, easing = TvEasing)

    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        // Items larger than the list just align to their start.
        if (size >= containerSize) return offset
        return offset - pivotPx
    }
}

@Composable
fun rememberPivot(pivot: Dp): BringIntoViewSpec {
    val px = with(LocalDensity.current) { pivot.toPx() }
    return remember(px) { PivotSpec(px) }
}

/** Plain bring-into-view that only scrolls when the item is cut off, with a smooth curve. */
object GentleSpec : BringIntoViewSpec {
    override val scrollAnimationSpec: AnimationSpec<Float> = tween(durationMillis = 240, easing = TvEasing)
}

fun KeyEvent.isDown() = type == KeyEventType.KeyDown
fun KeyEvent.isSelect() = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
fun KeyEvent.isBack() = key == Key.Back || key == Key.Escape
