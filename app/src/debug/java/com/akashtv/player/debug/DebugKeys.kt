package com.akashtv.player.debug

import android.app.Activity
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent

/** Debug only. Remembers the activity on screen so test key presses can be sent to it. */
object DebugTracker {
    @Volatile var top: Activity? = null
}

/** Debug only. Registers the tracker when the app starts. */
class DebugInit : ContentProvider() {
    override fun onCreate(): Boolean {
        val app = context?.applicationContext as? Application ?: return true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) { DebugTracker.top = activity }
            override fun onActivityPaused(activity: Activity) { if (DebugTracker.top === activity) DebugTracker.top = null }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        return true
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/**
 * Debug only. Holds a key the way a remote does: one down event, repeats every 50 ms after
 * 500 ms, then the up event. The emulator cannot hold a key from adb, so this stands in.
 *
 *   am broadcast -n com.akashtv/com.akashtv.player.debug.DebugKeyHold --es key DPAD_RIGHT --el ms 4000
 *   Extra "backat" (ms) presses Back while the key is still held.
 */
class DebugKeyHold : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val name = intent.getStringExtra("key") ?: "DPAD_RIGHT"
        val code = KeyEvent.keyCodeFromString(if (name.startsWith("KEYCODE_")) name else "KEYCODE_$name")
        val holdMs = intent.getLongExtra("ms", 3_000)
        val backAt = intent.getLongExtra("backat", -1)
        val main = Handler(Looper.getMainLooper())
        val down = SystemClock.uptimeMillis()
        fun send(action: Int, at: Long, repeat: Int, keyCode: Int = code, downTime: Long = down) {
            main.postAtTime({
                val e = KeyEvent(downTime, SystemClock.uptimeMillis(), action, keyCode, repeat)
                DebugTracker.top?.dispatchKeyEvent(e)
            }, at)
        }
        send(KeyEvent.ACTION_DOWN, down, 0)
        var t = 500L
        var n = 1
        while (t < holdMs) {
            send(KeyEvent.ACTION_DOWN, down + t, n++)
            t += 50
        }
        if (backAt in 1 until holdMs) {
            send(KeyEvent.ACTION_DOWN, down + backAt, 0, KeyEvent.KEYCODE_BACK, down + backAt)
            send(KeyEvent.ACTION_UP, down + backAt + 60, 0, KeyEvent.KEYCODE_BACK, down + backAt)
        }
        send(KeyEvent.ACTION_UP, down + holdMs, 0)
    }
}
