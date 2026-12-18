package com.akashtv.player.debug

import android.app.Activity
import android.os.Bundle
import android.util.Log
import com.akashtv.graph
import com.akashtv.player.PlayKind
import com.akashtv.player.PlayRequest
import com.akashtv.player.PlayerActivity
import com.akashtv.player.PlayerSettings
import com.akashtv.player.SubtitleStyle
import com.akashtv.player.TrackDefaults
import com.akashtv.player.dev.DevPlaybackRepository

/**
 * Debug only. Starts the player from adb with simple extras, using the in memory test repository.
 *
 *   am start -n com.akashtv/com.akashtv.player.debug.DebugPlayActivity --es preset series
 *   am start -n com.akashtv/com.akashtv.player.debug.DebugPlayActivity --es url https://... --es kind MOVIE --es title Test
 *
 * Optional extras: start (long, ms, -2 ask, -1 resume), container, autoplay, card (booleans),
 * subsize, subbg, subbottom (ints), orig, sublang, audiolang (language codes), channel (live stream id).
 */
class DebugPlayActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val graph = applicationContext.graph
        val dev = (graph.playbackOverride as? DevPlaybackRepository) ?: DevPlaybackRepository().also { graph.playbackOverride = it }
        val x = intent.extras ?: Bundle()

        if (x.containsKey("autoplay") || x.containsKey("card")) {
            dev.settings.value = PlayerSettings(
                autoplayNext = x.getBoolean("autoplay", true),
                nextEpisodeCard = x.getBoolean("card", true),
            )
        }
        if (x.containsKey("subsize") || x.containsKey("subbg") || x.containsKey("subbottom")) {
            dev.style.value = SubtitleStyle(
                sizePercent = x.getInt("subsize", 100),
                background = x.getInt("subbg", 1),
                bottomPercent = x.getInt("subbottom", 8),
            )
        }
        if (x.containsKey("orig") || x.containsKey("sublang") || x.containsKey("audiolang")) {
            dev.defaults = TrackDefaults(
                originalLanguage = x.getString("orig"),
                subtitleLanguage = x.getString("sublang", "en"),
                audioLanguage = x.getString("audiolang"),
            )
        }
        if (x.getBoolean("clear", false)) {
            dev.progress.clear()
            dev.choices.clear()
        }

        val preset = x.getString("preset")
        var request: PlayRequest? = when {
            preset == "live" -> {
                val id = x.getString("channel")?.toLongOrNull() ?: DevPlaybackRepository.CHANNELS.first().first.streamId
                val ch = DevPlaybackRepository.CHANNELS.firstOrNull { it.first.streamId == id } ?: DevPlaybackRepository.CHANNELS.first()
                PlayRequest(
                    kind = PlayKind.LIVE, contentKey = "live:${ch.first.streamId}", streamId = ch.first.streamId,
                    container = ch.second.container, title = ch.first.name, liveCategoryId = "dev", directUrl = ch.second.url,
                )
            }
            preset != null -> DevPlaybackRepository.PRESETS[preset]
            else -> x.getString("url")?.let { url ->
                PlayRequest(
                    kind = runCatching { PlayKind.valueOf(x.getString("kind", "MOVIE")) }.getOrDefault(PlayKind.MOVIE),
                    contentKey = x.getString("key") ?: "movie:adb-${url.hashCode()}",
                    container = x.getString("container") ?: url.substringBefore('?').substringAfterLast('.', "mp4"),
                    title = x.getString("title") ?: "Test stream",
                    episodeLabel = x.getString("episode"),
                    directUrl = url,
                )
            }
        }
        if (request != null && x.containsKey("start")) {
            @Suppress("DEPRECATION")
            val start = when (val v = x.get("start")) {
                is Number -> v.toLong()
                is String -> v.toLongOrNull()
                else -> null
            }
            request = request.copy(startPositionMs = start ?: request.startPositionMs)
        }
        if (request == null) {
            Log.w("AkashPlayer", "debug launcher: unknown preset or no url")
        } else {
            startActivity(PlayerActivity.intent(this, request))
        }
        finish()
    }
}
