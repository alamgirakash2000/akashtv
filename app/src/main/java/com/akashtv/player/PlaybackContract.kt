package com.akashtv.player

import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.Serializable

@Serializable
enum class PlayKind { MOVIE, EPISODE, LIVE, TRAILER }

/**
 * Everything the player needs to start one item. Passed to PlayerActivity as JSON.
 * It never holds credentials. The stream URL is built at play time by [PlaybackRepository.streamUrl].
 */
@Serializable
data class PlayRequest(
    val kind: PlayKind,
    /** Stable key for progress: "movie:<titleId>", "ep:<titleId>:<season>:<episode>", "live:<streamId>". */
    val contentKey: String,
    /** Library title id of the movie or the series. 0 for live and trailers. */
    val titleId: Long = 0,
    /** Provider id used in the stream URL (VOD stream id, episode id or live stream id). */
    val streamId: Long = 0,
    /** Container extension from the provider: mkv, mp4, avi, ts. */
    val container: String = "mp4",
    val title: String,
    /** "S2 E5" for episodes. */
    val episodeLabel: String? = null,
    val episodeTitle: String? = null,
    val overview: String? = null,
    val backdropUrl: String? = null,
    val logoUrl: String? = null,
    /** Provider series id for episodes. */
    val seriesId: Long? = null,
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    /** [START_ASK], [START_RESUME], 0 for the beginning, or an exact position in ms. */
    val startPositionMs: Long = START_ASK,
    val durationHintMs: Long = 0,
    /** Live: category of the channel, so Up and Down move inside it. */
    val liveCategoryId: String? = null,
    /** Direct URL that skips [PlaybackRepository.streamUrl]. Used for trailers. */
    val directUrl: String? = null,
) {
    companion object {
        /** Ask "Resume from 1:02:33" or "Start from beginning" when there is saved progress. */
        const val START_ASK = -2L
        /** Resume from saved progress without asking. */
        const val START_RESUME = -1L
    }
}

data class ResumePoint(val positionMs: Long, val durationMs: Long, val updatedAtMs: Long)

/** A remembered track choice. Language codes are ISO 639 as Media3 reports them. */
@Serializable
data class TrackChoice(
    val audioLanguage: String? = null,
    val audioLabel: String? = null,
    val subtitleLanguage: String? = null,
    val subtitleLabel: String? = null,
    val subtitlesOff: Boolean = true,
)

/** Per profile defaults, used when nothing is remembered for the series or title. */
data class TrackDefaults(
    /** Prefer the original audio track of the title. */
    val preferOriginalAudio: Boolean = true,
    /** Preferred audio language when original is unknown, ISO 639-1. */
    val audioLanguage: String? = null,
    /** Subtitle language to use, or null for off. */
    val subtitleLanguage: String? = "en",
    /** Only turn subtitles on when the audio language is NOT one of these. */
    val subtitlesUnlessAudioIn: Set<String> = setOf("en", "bn"),
    /** Original language of the title from TMDB, if known. */
    val originalLanguage: String? = null,
)

@Serializable
data class SubtitleStyle(
    /** Text size as a percent of the default (50 to 200). */
    val sizePercent: Int = 100,
    val textColor: Long = 0xFFFFFFFF,
    /** 0 none, 1 drop shadow, 2 dark box. */
    val background: Int = 1,
    /** Distance from the bottom edge as a percent of the screen height. */
    val bottomPercent: Int = 8,
)

data class PlayerSettings(
    val autoplayNext: Boolean = true,
    val nextEpisodeCard: Boolean = true,
    val spoilerFree: Boolean = false,
)

data class LiveChannelInfo(
    val streamId: Long,
    val name: String,
    val logoUrl: String?,
    val number: Int,
    val categoryId: String?,
)

data class Programme(val title: String, val startMs: Long, val endMs: Long, val description: String? = null)

data class NowNext(val now: Programme?, val next: Programme?)

data class ExternalSubtitle(val url: String, val language: String?, val label: String, val mimeType: String)

/** What the player needs from the rest of the app. Implemented over the database. */
interface PlaybackRepository {
    /** Full stream URL. It holds the credentials, so never log it or show it. */
    suspend fun streamUrl(request: PlayRequest): String

    suspend fun resumePoint(contentKey: String): ResumePoint?

    /** Called every 5 s, on pause and on exit. Marks finished past 92 percent. */
    suspend fun saveProgress(request: PlayRequest, positionMs: Long, durationMs: Long)

    /** Next episode of the same series, or null. */
    suspend fun nextEpisode(request: PlayRequest): PlayRequest?

    /** Remembered choice for this series (or movie) and the current profile. */
    suspend fun trackChoice(request: PlayRequest): TrackChoice?

    suspend fun saveTrackChoice(request: PlayRequest, choice: TrackChoice)

    suspend fun trackDefaults(request: PlayRequest): TrackDefaults

    fun subtitleStyle(): Flow<SubtitleStyle>

    fun playerSettings(): Flow<PlayerSettings>

    /** Channels in the same category as the request, in list order. */
    suspend fun liveChannels(request: PlayRequest): List<LiveChannelInfo>

    suspend fun nowNext(streamId: Long): NowNext?

    suspend fun saveLastChannel(streamId: Long)

    suspend fun externalSubtitles(request: PlayRequest): List<ExternalSubtitle>

    suspend fun reportProblem(request: PlayRequest, reason: String)

    /** Build a request for a live channel by id. */
    suspend fun liveRequest(streamId: Long): PlayRequest?
}
