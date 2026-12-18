package com.akashtv.ui.details

import com.akashtv.data.db.EpisodeEntity
import com.akashtv.data.db.VodEntity
import com.akashtv.data.db.WatchEntity
import com.akashtv.ui.common.Format

/** What the big button on the details page does. */
data class PlayTarget(
    val label: String,
    /** Saved position to resume from, 0 when starting fresh. */
    val resumeMs: Long,
    val episode: EpisodeEntity? = null,
    val vod: VodEntity? = null,
)

object NextUp {
    /** Under this much progress a title counts as not started. */
    const val MIN_PROGRESS_MS = 30_000L

    /** Movie: resume the latest unfinished copy, otherwise play the chosen version. */
    fun movie(watches: List<WatchEntity>, versions: List<VodEntity>, chosen: VodEntity?): PlayTarget {
        val w = watches
            .filter { it.contentKey.startsWith("movie:") && !it.finished && it.positionMs >= MIN_PROGRESS_MS }
            .maxByOrNull { it.updatedAt }
        if (w != null) {
            val v = versions.firstOrNull { it.streamId == w.streamId } ?: chosen
            return PlayTarget("Resume ${Format.clock(w.positionMs)}", w.positionMs, vod = v)
        }
        return PlayTarget("Play", 0, vod = chosen)
    }

    /**
     * Series: the episode in progress, or the one after the last finished episode, or the first
     * episode. Episodes must be in watching order.
     */
    fun series(episodes: List<EpisodeEntity>, watches: List<WatchEntity>): PlayTarget? {
        if (episodes.isEmpty()) return null
        // Matched by season and episode, never by the provider id, which changes on a new upload.
        val epWatches = watches.filter { it.contentKey.startsWith("ep:") && it.season != null && it.episode != null }
        val last = epWatches.maxByOrNull { it.updatedAt }
            ?: return PlayTarget("Play ${label(episodes.first())}", 0, episode = episodes.first())
        val idx = episodes.indexOfFirst { it.season == last.season && it.episode == last.episode }
        if (idx < 0) return PlayTarget("Play ${label(episodes.first())}", 0, episode = episodes.first())
        val cur = episodes[idx]
        if (!last.finished && last.positionMs >= MIN_PROGRESS_MS) {
            return PlayTarget("Resume ${label(cur)}", last.positionMs, episode = cur)
        }
        if (!last.finished) return PlayTarget("Play ${label(cur)}", 0, episode = cur)
        // Finished: the next episode that is not finished yet.
        val done = epWatches.filter { it.finished }.map { it.season to it.episode }.toHashSet()
        val next = episodes.drop(idx + 1).firstOrNull { (it.season to it.episode) !in done }
            ?: return PlayTarget("Play ${label(episodes.first())}", 0, episode = episodes.first())
        return PlayTarget("Play ${label(next)}", 0, episode = next)
    }

    fun label(e: EpisodeEntity) = "S${e.season} E${e.episode}"
}
