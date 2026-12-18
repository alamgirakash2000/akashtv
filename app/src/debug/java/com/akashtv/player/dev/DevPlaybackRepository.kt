package com.akashtv.player.dev

import com.akashtv.player.ExternalSubtitle
import com.akashtv.player.LiveChannelInfo
import com.akashtv.player.NowNext
import com.akashtv.player.PlayKind
import com.akashtv.player.PlayRequest
import com.akashtv.player.PlaybackRepository
import com.akashtv.player.PlayerSettings
import com.akashtv.player.Programme
import com.akashtv.player.ResumePoint
import com.akashtv.player.SubtitleStyle
import com.akashtv.player.TrackChoice
import com.akashtv.player.TrackDefaults
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * In memory repository for testing the player with public test streams. Debug builds only.
 * Progress, track choices and the last channel live as long as the process.
 */
class DevPlaybackRepository : PlaybackRepository {

    val progress = ConcurrentHashMap<String, ResumePoint>()
    val choices = ConcurrentHashMap<String, TrackChoice>()
    val reports = mutableListOf<String>()
    @Volatile var lastChannel: Long = 0
    @Volatile var defaults = TrackDefaults()
    val style = MutableStateFlow(SubtitleStyle())
    val settings = MutableStateFlow(PlayerSettings())

    override suspend fun streamUrl(request: PlayRequest): String =
        request.directUrl ?: SERIES.firstOrNull { it.contentKey == request.contentKey }?.directUrl
            ?: CHANNELS.firstOrNull { it.first.streamId == request.streamId && request.kind == PlayKind.LIVE }?.second?.url
            ?: error("No test stream for this request")

    override suspend fun resumePoint(contentKey: String): ResumePoint? = progress[contentKey]

    override suspend fun saveProgress(request: PlayRequest, positionMs: Long, durationMs: Long) {
        progress[request.contentKey] = ResumePoint(positionMs, durationMs, System.currentTimeMillis())
    }

    override suspend fun nextEpisode(request: PlayRequest): PlayRequest? {
        val i = SERIES.indexOfFirst { it.contentKey == request.contentKey }
        return if (i >= 0) SERIES.getOrNull(i + 1) else null
    }

    private fun choiceKey(r: PlayRequest) = r.seriesId?.let { "series:$it" } ?: r.contentKey

    override suspend fun trackChoice(request: PlayRequest): TrackChoice? = choices[choiceKey(request)]

    override suspend fun saveTrackChoice(request: PlayRequest, choice: TrackChoice) {
        choices[choiceKey(request)] = choice
    }

    override suspend fun trackDefaults(request: PlayRequest): TrackDefaults = defaults

    override fun subtitleStyle(): Flow<SubtitleStyle> = style

    override fun playerSettings(): Flow<PlayerSettings> = settings

    override suspend fun liveChannels(request: PlayRequest): List<LiveChannelInfo> = CHANNELS.map { it.first }

    override suspend fun nowNext(streamId: Long): NowNext? {
        val ch = CHANNELS.firstOrNull { it.first.streamId == streamId } ?: return null
        val slot = 30 * 60_000L
        val start = System.currentTimeMillis() / slot * slot
        val shows = ch.second.shows
        val k = (start / slot).toInt()
        return NowNext(
            now = Programme(shows[k.mod(shows.size)], start, start + slot, "Test programme"),
            next = Programme(shows[(k + 1).mod(shows.size)], start + slot, start + 2 * slot, "Test programme"),
        )
    }

    override suspend fun saveLastChannel(streamId: Long) {
        lastChannel = streamId
    }

    override suspend fun externalSubtitles(request: PlayRequest): List<ExternalSubtitle> =
        EXTERNAL_SUBS[request.contentKey].orEmpty()

    override suspend fun reportProblem(request: PlayRequest, reason: String) {
        synchronized(reports) { reports += "${request.contentKey}: $reason" }
    }

    override suspend fun liveRequest(streamId: Long): PlayRequest? {
        val (info, stream) = CHANNELS.firstOrNull { it.first.streamId == streamId } ?: return null
        return PlayRequest(
            kind = PlayKind.LIVE,
            contentKey = "live:$streamId",
            streamId = streamId,
            container = stream.container,
            title = info.name,
            liveCategoryId = info.categoryId,
            directUrl = stream.url,
        )
    }

    class TestStream(val url: String, val container: String, val shows: List<String>)

    companion object {
        /** Laptop address as seen from the emulator. Serves the local TS live stream and test subtitles. */
        const val HOST = "http://10.0.2.2:8765"

        val CHANNELS: List<Pair<LiveChannelInfo, TestStream>> = listOf(
            LiveChannelInfo(9001, "Unified Test Live", null, 101, "dev") to TestStream(
                "https://demo.unified-streaming.com/k8s/live/stable/live.isml/.m3u8", "m3u8",
                listOf("Morning Test Card", "Clock Countdown", "Signal Check", "Late Test Card"),
            ),
            LiveChannelInfo(9002, "DW English", null, 102, "dev") to TestStream(
                "https://dwamdstream102.akamaized.net/hls/live/2015525/dwstream102/index.m3u8", "m3u8",
                listOf("DW News", "Focus on Europe", "Business Update", "Kick off!"),
            ),
            LiveChannelInfo(9003, "Local TS Live", null, 103, "dev") to TestStream(
                "$HOST/live.ts", "ts",
                listOf("Premier League: Arsenal vs Chelsea", "Match of the Day", "Football Extra", "Highlights"),
            ),
            LiveChannelInfo(9004, "IVS Test Channel", null, 104, "dev") to TestStream(
                "https://fcc3ddae59ed.us-west-2.playback.live-video.net/api/video/v1/us-west-2.893648527354.channel.DmumNckWFTqz.m3u8", "m3u8",
                listOf("Test Pattern", "Stream Health", "Night Loop", "Stand By"),
            ),
        )

        private const val ANGEL = "https://storage.googleapis.com/shaka-demo-assets/angel-one-hls/hls.m3u8"
        private const val ELEPHANTS = "https://playertest.longtailvideo.com/adaptive/elephants_dream_v4/index.m3u8"

        /** A pretend series with three episodes, for the next episode card and remembered tracks. */
        val SERIES: List<PlayRequest> = listOf(
            PlayRequest(
                kind = PlayKind.EPISODE, contentKey = "ep:dev-1", seriesId = 77, seasonNumber = 1, episodeNumber = 1,
                container = "m3u8", title = "Angel One", episodeLabel = "S1 E1", episodeTitle = "The Arrival",
                overview = "A short test episode with five audio languages and four subtitle languages.",
                directUrl = ANGEL,
            ),
            PlayRequest(
                kind = PlayKind.EPISODE, contentKey = "ep:dev-2", seriesId = 77, seasonNumber = 1, episodeNumber = 2,
                container = "m3u8", title = "Angel One", episodeLabel = "S1 E2", episodeTitle = "The Return",
                overview = "The same stream again, to check that the audio and subtitle choice carries over.",
                directUrl = ANGEL,
            ),
            PlayRequest(
                kind = PlayKind.EPISODE, contentKey = "ep:dev-3", seriesId = 77, seasonNumber = 1, episodeNumber = 3,
                container = "m3u8", title = "Angel One", episodeLabel = "S1 E3", episodeTitle = "Elephants Dream",
                overview = "A longer episode with English, Spanish and commentary audio.",
                directUrl = ELEPHANTS,
            ),
        )

        val EXTERNAL_SUBS: Map<String, List<ExternalSubtitle>> = mapOf(
            "movie:dev-sintel" to listOf(
                ExternalSubtitle("https://media.xiph.org/sintel/subtitles/sintel_en.srt", "en", "English", "application/x-subrip"),
                ExternalSubtitle("https://media.xiph.org/sintel/subtitles/sintel_de.srt", "de", "German", "application/x-subrip"),
                ExternalSubtitle("https://media.xiph.org/sintel/subtitles/sintel_es.srt", "es", "Spanish", "application/x-subrip"),
                ExternalSubtitle("$HOST/sintel_bn.srt", "bn", "Bangla", "application/x-subrip"),
            ),
            "movie:dev-bangla" to listOf(
                ExternalSubtitle("$HOST/bangla_test.srt", "bn", "Bangla", "application/x-subrip"),
            ),
        )

        /** Ready made requests for the debug launcher, by name. */
        val PRESETS: Map<String, PlayRequest> = mapOf(
            "movie" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-sintel", container = "mp4", title = "Sintel",
                overview = "A lonely young woman, Sintel, helps and befriends a dragon, whom she calls Scales. When he is kidnapped by an adult dragon, Sintel sets out on a dangerous quest to find him.",
                directUrl = "https://archive.org/download/Sintel/sintel-2048-stereo_512kb.mp4",
            ),
            "bunny" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-bunny", container = "mp4", title = "Big Buck Bunny",
                overview = "A giant rabbit takes revenge on three bullies.",
                directUrl = "https://storage.googleapis.com/exoplayer-test-media-0/BigBuckBunny_320x180.mp4",
            ),
            "mkv" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-mkv", container = "mkv", title = "Android Screens (MKV)",
                directUrl = "https://storage.googleapis.com/exoplayer-test-media-1/mkv/android-screens-lavf-56.36.100-aac-avc-main-1280x720.mkv",
            ),
            "mkvsubs" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-mkvsubs", container = "mkv", title = "Android Screens (MKV with SRT)",
                directUrl = "https://storage.googleapis.com/exoplayer-test-media-1/mkv/android-screens-with-subrip.mkv",
            ),
            "hevc" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-hevc", container = "mkv", title = "Jellyfish HEVC",
                directUrl = "https://repo.jellyfin.org/archive/jellyfish/media/jellyfish-3-mbps-hd-hevc.mkv",
            ),
            "hls" to SERIES[0].copy(kind = PlayKind.MOVIE, contentKey = "movie:dev-angel", seriesId = null, episodeLabel = null, episodeTitle = null),
            "hls2" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-elephants", container = "m3u8", title = "Elephants Dream",
                directUrl = ELEPHANTS,
            ),
            "bipbop" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-bipbop", container = "m3u8", title = "Bip Bop (AAC, AC3, E-AC3)",
                directUrl = "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_ts/master.m3u8",
            ),
            "ac3" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-ac3", container = "mp4", title = "AC3 in MP4",
                directUrl = "https://samples.mplayerhq.hu/archive/audio/ac3/mov+h264+ac3++AC3inMP4.mp4",
            ),
            "ac3ts" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-ac3ts", container = "ts", title = "AC3 in TS",
                directUrl = "https://samples.mplayerhq.hu/archive/audio/ac3/mpegts+h264+ac3++skyoneHD_h264_sample.ts",
            ),
            "eac3" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-eac3", container = "mkv", title = "E-AC3 5.1 in MKV",
                directUrl = "https://samples.mplayerhq.hu/Matroska/H264+EAC3.mkv",
            ),
            "dts" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-dts", container = "mkv", title = "DTS in MKV",
                directUrl = "https://samples.mplayerhq.hu/A-codecs/DTS/Edward.Scissorhands.x264.DTS-4.0-48_24.mkv",
            ),
            "bangla" to PlayRequest(
                kind = PlayKind.MOVIE, contentKey = "movie:dev-bangla", container = "mp4", title = "আমার সোনার বাংলা",
                overview = "বাংলা লেখা ঠিকমতো দেখা যাচ্ছে কি না, তা পরীক্ষা করার জন্য একটি ছোট ভিডিও। Mixed English text too.",
                directUrl = "https://media.w3.org/2010/05/sintel/trailer.mp4",
            ),
            "trailer" to PlayRequest(
                kind = PlayKind.TRAILER, contentKey = "trailer:dev", container = "mp4", title = "Sintel (trailer)",
                directUrl = "https://media.w3.org/2010/05/sintel/trailer.mp4",
            ),
            "series" to SERIES[0],
        )
    }
}
