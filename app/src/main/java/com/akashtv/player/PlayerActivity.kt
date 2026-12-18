package com.akashtv.player

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.akashtv.graph
import com.akashtv.player.ui.PlayerScreen
import kotlinx.serialization.json.Json

/** Full screen player for movies, episodes, live channels and trailers. */
class PlayerActivity : ComponentActivity() {

    private var controller: PlayerController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = readRequest(intent)
        if (request == null) {
            Log.w(TAG, "no play request")
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        val c = PlayerController(
            context = this,
            repo = graph.playback,
            first = request,
            scope = lifecycleScope,
            onExit = { finish() },
        )
        controller = c
        setContent { PlayerScreen(c) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readRequest(intent)?.let { controller?.play(it) }
    }

    override fun onStart() {
        super.onStart()
        controller?.onStart()
    }

    override fun onStop() {
        controller?.onStop()
        super.onStop()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val c = controller ?: return super.dispatchKeyEvent(event)
        return c.onKey(event) || super.dispatchKeyEvent(event)
    }

    private fun readRequest(intent: Intent?): PlayRequest? {
        val raw = intent?.getStringExtra(EXTRA_REQUEST) ?: return null
        return runCatching { json.decodeFromString(PlayRequest.serializer(), raw) }.getOrNull()
    }

    companion object {
        const val EXTRA_REQUEST = "request"
        private const val TAG = "AkashPlayer"
        private val json = Json { ignoreUnknownKeys = true }

        fun intent(context: Context, request: PlayRequest): Intent =
            Intent(context, PlayerActivity::class.java)
                .putExtra(EXTRA_REQUEST, json.encodeToString(PlayRequest.serializer(), request))
    }
}
