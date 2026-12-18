package com.akashtv.ui.common

import android.content.Context
import android.util.Log
import com.akashtv.AppGraph
import com.akashtv.data.ContinueItem
import com.akashtv.data.PlayRequests
import com.akashtv.data.db.ChannelEntity
import com.akashtv.data.db.EpisodeEntity
import com.akashtv.data.db.Kind
import com.akashtv.data.db.TitleEntity
import com.akashtv.data.db.VodEntity
import com.akashtv.player.PlayRequest
import com.akashtv.player.PlayerActivity
import com.akashtv.trailer.Trailers

/**
 * Starts the player. The provider allows one stream at a time, so every preview (hero
 * trailer, Live TV preview) is stopped first.
 */
object Play {
    /** The Live TV screen puts its preview stopper here while a preview is open. */
    @Volatile var stopLivePreview: (() -> Unit)? = null

    /** True while the full screen player is in front. Previews stay off meanwhile. */
    @Volatile var playerOpen: Boolean = false

    /** Set when the player opens, so the screen puts focus back on the card that was played. */
    @Volatile var restoreFocusOnReturn: Boolean = false

    fun start(context: Context, request: PlayRequest) {
        Trailers.stopPreviews()
        stopLivePreview?.invoke()
        stopLivePreview = null
        playerOpen = true
        restoreFocusOnReturn = true
        Log.i(TAG, "play ${request.kind} title=${request.titleId}")
        context.startActivity(PlayerActivity.intent(context, request))
    }

    /** The version the profile picked last time, or the first one. */
    suspend fun pickVersion(graph: AppGraph, t: TitleEntity, versions: List<VodEntity>? = null): VodEntity? {
        val list = versions ?: graph.db.catalog().versionsOf(t.id)
        if (list.isEmpty()) return null
        val chosen = graph.users.stateNow(t.id).versionStreamId
        return list.firstOrNull { it.streamId == chosen } ?: list.first()
    }

    suspend fun movie(context: Context, graph: AppGraph, t: TitleEntity, start: Long, vod: VodEntity? = null) {
        val v = vod ?: pickVersion(graph, t) ?: return
        start(context, PlayRequests.movie(t, v, start))
    }

    fun episode(context: Context, t: TitleEntity, e: EpisodeEntity, start: Long) {
        start(context, PlayRequests.episode(t, e, start))
    }

    fun live(context: Context, c: ChannelEntity) {
        start(context, PlayRequests.live(c))
    }

    /** Continue Watching resumes where the profile stopped. */
    suspend fun resume(context: Context, graph: AppGraph, item: ContinueItem) {
        val t = item.title
        if (t.kind == Kind.MOVIE) {
            val v = graph.db.catalog().vod(item.streamId) ?: pickVersion(graph, t) ?: return
            start(context, PlayRequests.movie(t, v, PlayRequest.START_RESUME))
        } else {
            // Looked up again by season and episode: the provider may have uploaded it again under a new id.
            val s = item.season ?: item.episode?.season
            val n = item.episodeNumber ?: item.episode?.episode
            suspend fun find() = if (s != null && n != null) graph.db.episodes().find(t.id, s, n) else null
            val e = find() ?: runCatching { graph.enricher.ensureEpisodes(t.id) }.let { find() }
                ?: item.episode ?: graph.db.episodes().get(item.streamId) ?: return
            start(context, PlayRequests.episode(t, e, if (item.positionMs > 0) PlayRequest.START_RESUME else 0))
        }
    }

    private const val TAG = "AkashUi"
}
