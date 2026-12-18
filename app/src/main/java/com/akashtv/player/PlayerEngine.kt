package com.akashtv.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ts.DefaultTsPayloadReaderFactory
import androidx.media3.extractor.ts.TsExtractor
import java.util.Locale
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient

/** Builds the ExoPlayer and the media items. */
@OptIn(UnstableApi::class)
object PlayerEngine {

    /** IPTV panels accept the VLC user agent almost everywhere. Change it here if a panel refuses it. */
    const val USER_AGENT = "VLC/3.0.21 LibVLC/3.0.21"

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    fun build(context: Context): ExoPlayer {
        // Platform decoders first. FFmpeg only steps in for audio the device cannot decode (DTS, TrueHD and so on).
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        // Live channels come as MPEG-TS over plain HTTP. Many IPTV encoders send no IDR frames
        // and no access unit delimiters, so both flags are needed to start fast and cleanly.
        val extractors = DefaultExtractorsFactory()
            .setTsExtractorFlags(
                DefaultTsPayloadReaderFactory.FLAG_ALLOW_NON_IDR_KEYFRAMES or
                    DefaultTsPayloadReaderFactory.FLAG_DETECT_ACCESS_UNITS or
                    DefaultTsPayloadReaderFactory.FLAG_ENABLE_HDMV_DTS_AUDIO_STREAMS,
            )
            .setTsExtractorTimestampSearchBytes(1500 * TsExtractor.TS_PACKET_SIZE)
            .setConstantBitrateSeekingEnabled(true)

        val httpFactory = OkHttpDataSource.Factory(http).setUserAgent(USER_AGENT)
        val dataSource = DefaultDataSource.Factory(context, httpFactory)
        val mediaSources = DefaultMediaSourceFactory(dataSource, extractors)

        // Enough buffer to ride out short drops, small enough for the 2 GB stick.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(20_000, 50_000, 1_500, 3_000)
            .build()

        val audio = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        return ExoPlayer.Builder(context, renderers)
            .setMediaSourceFactory(mediaSources)
            .setLoadControl(loadControl)
            .setAudioAttributes(audio, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
    }

    fun isHls(url: String, container: String?): Boolean {
        if (container.equals("m3u8", ignoreCase = true)) return true
        val path = runCatching { Uri.parse(url).path }.getOrNull() ?: url
        return path.lowercase(Locale.ROOT).endsWith(".m3u8")
    }

    fun mediaItem(url: String, request: PlayRequest, subtitles: List<ExternalSubtitle>): MediaItem {
        val builder = MediaItem.Builder()
            .setUri(url)
            .setMediaId(request.contentKey)
        when {
            isHls(url, request.container) -> builder.setMimeType(MimeTypes.APPLICATION_M3U8)
            request.container.equals("ts", ignoreCase = true) -> builder.setMimeType(MimeTypes.VIDEO_MP2T)
            request.container.equals("mkv", ignoreCase = true) -> builder.setMimeType(MimeTypes.VIDEO_MATROSKA)
            request.container.equals("mp4", ignoreCase = true) -> builder.setMimeType(MimeTypes.VIDEO_MP4)
        }
        if (subtitles.isNotEmpty()) {
            builder.setSubtitleConfigurations(
                subtitles.map { s ->
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(s.url))
                        .setMimeType(subtitleMime(s))
                        .setLanguage(s.language)
                        .setLabel(s.label)
                        .setSelectionFlags(0)
                        .build()
                },
            )
        }
        return builder.build()
    }

    /** Providers often serve .srt as text/plain, so the extension decides. */
    private fun subtitleMime(s: ExternalSubtitle): String {
        val path = s.url.substringBefore('?').lowercase(Locale.ROOT)
        return when {
            path.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            path.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            path.endsWith(".ass") || path.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            s.mimeType.isNotBlank() -> s.mimeType
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }
}
