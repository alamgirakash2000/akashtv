package com.akashtv.ui.common

import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Measures how long a D-pad press takes to reach the screen: from the time the key event was
 * made to the start of the frame that draws the new focus. Logged under "AkashPerf".
 */
object KeyLatency {
    private const val TAG = "AkashPerf"
    @Volatile private var pending = false

    fun onKey(event: KeyEvent, scope: CoroutineScope) {
        if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount > 0 || pending) return
        val dpad = when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN -> true
            else -> false
        }
        if (!dpad) return
        val at = event.eventTime
        pending = true
        scope.launch {
            // The first frame after the key is the one that shows the focus move.
            withFrameNanos { }
            pending = false
            Log.i(TAG, "key to frame ${SystemClock.uptimeMillis() - at}ms")
        }
    }
}
