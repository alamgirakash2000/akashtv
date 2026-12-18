package com.akashtv.player

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.ui.PlayerView
import com.akashtv.player.logic.PressClassifier
import com.akashtv.player.logic.PressKind
import com.akashtv.player.logic.ResumeRules
import com.akashtv.player.logic.ScrubMath
import com.akashtv.player.logic.SeekTiming
import com.akashtv.player.logic.StartDecision
import com.akashtv.player.logic.TapSeekStacker
import com.akashtv.player.logic.TimeText
import com.akashtv.player.logic.TrackNames
import com.akashtv.player.logic.TrackPick
import com.akashtv.player.logic.TrackRef
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Saves must finish even when the screen is already gone. */
internal object PlayerScope {
    val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

/**
 * The brain of the player. Owns the ExoPlayer, all screen state and every remote key.
 * Compose only draws what is here. Keys never go through Compose focus, which keeps the
 * D-pad behaviour exact and predictable.
 */
@OptIn(UnstableApi::class)
class PlayerController(
    private val context: Context,
    private val repo: PlaybackRepository,
    first: PlayRequest,
    private val scope: CoroutineScope,
    private val onExit: () -> Unit,
) : Player.Listener, AnalyticsListener {

    // Playback
    var player: ExoPlayer? by mutableStateOf(null)
        private set
    var request: PlayRequest by mutableStateOf(first)
        private set
    var positionMs by mutableLongStateOf(0L)
        private set
    var durationMs by mutableLongStateOf(0L)
        private set
    var bufferedMs by mutableLongStateOf(0L)
        private set
    var playing by mutableStateOf(true)
        private set
    var buffering by mutableStateOf(true)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var clockMs by mutableLongStateOf(System.currentTimeMillis())
        private set
    var pendingSeekMs by mutableLongStateOf(0L)
        private set

    // Overlays
    var controlsVisible by mutableStateOf(false)
        private set
    var controlsRow by mutableStateOf(ControlsRow.TIMELINE)
        private set
    var buttonIndex by mutableIntStateOf(0)
        private set
    var infoVisible by mutableStateOf(false)
        private set
    var panel: Panel? by mutableStateOf(null)
        private set
    var resumeAsk: ResumeAsk? by mutableStateOf(null)
        private set
    var nextCard: NextCard? by mutableStateOf(null)
        private set
    var pauseScreen by mutableStateOf(false)
        private set
    var tapSeek: TapSeekUi? by mutableStateOf(null)
        private set
    var scrub: ScrubUi? by mutableStateOf(null)
        private set
    var flash: Flash? by mutableStateOf(null)
        private set
    var reconnecting by mutableStateOf(false)
        private set
    var error: String? by mutableStateOf(null)
        private set
    var statsVisible by mutableStateOf(false)
        private set
    var statsLines by mutableStateOf(emptyList<Pair<String, String>>())
        private set
    var toast: String? by mutableStateOf(null)
        private set
    var nightMode by mutableStateOf(false)
        private set
    var sleep: SleepTimer? by mutableStateOf(null)
        private set

    // Tracks
    var audioTracks by mutableStateOf(emptyList<TrackItem>())
        private set
    var textTracks by mutableStateOf(listOf(offItem(true)))
        private set

    // Live
    var channels by mutableStateOf(emptyList<LiveChannelInfo>())
        private set
    var channelIndex by mutableIntStateOf(-1)
        private set
    var bannerIndex by mutableIntStateOf(-1)
        private set
    var bannerVisible by mutableStateOf(false)
        private set
    val guideData = mutableStateMapOf<Long, NowNext>()

    val isLive: Boolean get() = request.kind == PlayKind.LIVE
    val hasNext: Boolean get() = nextRequest != null

    private val stats = PlaybackStats()
    private val night = NightMode()
    private val stacker = TapSeekStacker()
    private var view: PlayerView? = null
    private var style = SubtitleStyle()
    private var settings = PlayerSettings()

    private var generation = 0
    private var started = false
    private var wasPlayingAtStop = true
    private var initialTracksApplied = false
    private var trackChoice: TrackChoice? = null
    private var trackDefaults = TrackDefaults()
    private var nextRequest: PlayRequest? = null
    private var cardDismissed = false
    private var lastGoodPositionMs = 0L
    private var retryAttempt = 0
    private var itemEverReady = false
    private var retryStartedAt = 0L
    private var lastLoadErrorAt = 0L
    private var readySince = 0L
    private var serial = 0

    private data class Press(val code: Int, val downAt: Long)
    private var press: Press? = null
    private var ignoreUntilUp: Int? = null
    private var scrubStartedAt = 0L
    /** For the timing lines in the log: when this item was asked for and when the last seek was sent. */
    private var startAt = 0L
    private var seekAt = 0L

    private var loadJob: Job? = null
    private var tickJob: Job? = null
    private var hideJob: Job? = null
    private var infoJob: Job? = null
    private var bannerJob: Job? = null
    private var holdJob: Job? = null
    private var scrubJob: Job? = null
    private var tapJob: Job? = null
    private var fadeJob: Job? = null
    private var pauseIdleJob: Job? = null
    private var retryJob: Job? = null
    private var countdownJob: Job? = null
    private var switchJob: Job? = null
    private var toastJob: Job? = null
    private var flowJobs: List<Job> = emptyList()
    private var subsLifted = false

    // ---------------------------------------------------------------- lifecycle

    fun attachView(v: PlayerView) {
        view = v
        v.player = player
        v.subtitleView?.let { SubtitleLook.apply(it, style, SubtitleLook.typeface(context)) }
        applyLift()
    }

    /** Push subtitles above the controls or the next episode card while they are on screen. */
    fun liftSubtitles(up: Boolean) {
        subsLifted = up
        applyLift()
    }

    private fun applyLift() {
        val base = style.bottomPercent.coerceIn(0, 40) / 100f
        view?.subtitleView?.setBottomPaddingFraction(if (subsLifted) maxOf(base, 0.32f) else base)
    }

    fun onStart() {
        if (player != null) return
        val p = PlayerEngine.build(context)
        p.addListener(this)
        p.addAnalyticsListener(this)
        p.addAnalyticsListener(stats)
        player = p
        view?.player = p
        flowJobs = listOf(
            scope.launch {
                repo.subtitleStyle().collect { s ->
                    style = s
                    view?.subtitleView?.let { SubtitleLook.apply(it, s, SubtitleLook.typeface(context)) }
                    applyLift()
                }
            },
            scope.launch { repo.playerSettings().collect { settings = it } },
        )
        startTicker()
        if (!started) {
            started = true
            startItem(request)
        } else {
            // Back from the home screen: pick up where we were.
            val decision = if (isLive) null else StartDecision.At(lastGoodPositionMs)
            startItem(request, decision, playWhenReady = wasPlayingAtStop)
        }
    }

    fun onStop() {
        val p = player ?: return
        wasPlayingAtStop = p.playWhenReady || resumeAsk != null
        if (p.mediaItemCount > 0) Log.i(TAG, "stop at ${TimeText.clock(p.currentPosition)} (${p.currentPosition} ms)")
        saveNow()
        listOf(loadJob, tickJob, hideJob, infoJob, bannerJob, holdJob, scrubJob, tapJob, fadeJob, pauseIdleJob, retryJob, countdownJob, switchJob)
            .forEach { it?.cancel() }
        flowJobs.forEach { it.cancel() }
        stacker.flush()
        pendingSeekMs = 0
        scrub = null
        press = null
        night.release()
        view?.player = null
        p.removeListener(this)
        p.release()
        player = null
    }

    /** A new request from outside, for example a second intent while open. */
    fun play(req: PlayRequest) {
        closeAllOverlays()
        startItem(req)
    }

    fun exit() {
        saveNow()
        onExit()
    }

    // ---------------------------------------------------------------- items

    private fun startItem(req: PlayRequest, override: StartDecision? = null, playWhenReady: Boolean = true) {
        val p = player ?: return
        if (p.mediaItemCount > 0) saveNow()
        generation++
        val gen = generation
        loadJob?.cancel()
        retryJob?.cancel()
        countdownJob?.cancel()
        // Only one provider connection at a time: stop the old stream before anything else.
        p.stop()
        p.clearMediaItems()
        stats.reset()
        request = req
        resetItemState()
        Log.i(TAG, "start ${req.kind} ${req.contentKey}")
        startAt = SystemClock.elapsedRealtime()
        loadJob = scope.launch {
            val url = try {
                req.directUrl ?: withContext(Dispatchers.IO) { repo.streamUrl(req) }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                Log.w(TAG, "no stream url for ${req.contentKey}: ${t.javaClass.simpleName}")
                showError("This title is not available right now.")
                return@launch
            }
            val vod = req.kind == PlayKind.MOVIE || req.kind == PlayKind.EPISODE
            val subs = if (vod) safe { repo.externalSubtitles(req) }.orEmpty() else emptyList()
            trackChoice = if (req.kind != PlayKind.TRAILER) safe { repo.trackChoice(req) } else null
            trackDefaults = safe { repo.trackDefaults(req) } ?: TrackDefaults()
            val decision = override ?: when (req.kind) {
                PlayKind.LIVE -> StartDecision.At(C.TIME_UNSET)
                PlayKind.TRAILER -> StartDecision.At(req.startPositionMs.coerceAtLeast(0))
                else -> ResumeRules.decide(req.startPositionMs, safe { repo.resumePoint(req.contentKey) }, System.currentTimeMillis())
            }
            if (gen != generation) return@launch
            applyStartTrackParams(p)
            val item = PlayerEngine.mediaItem(url, req, subs)
            when (decision) {
                is StartDecision.Ask -> p.setMediaItem(item, decision.resumeAtMs)
                is StartDecision.At ->
                    if (decision.positionMs == C.TIME_UNSET || req.kind == PlayKind.LIVE) p.setMediaItem(item)
                    else p.setMediaItem(item, decision.positionMs)
            }
            p.volume = 1f
            p.setPlaybackSpeed(if (req.kind == PlayKind.LIVE) 1f else speed)
            p.playWhenReady = decision !is StartDecision.Ask && playWhenReady
            playing = p.playWhenReady
            p.prepare()
            when (decision) {
                is StartDecision.Ask -> Log.i(TAG, "start asks to resume at ${decision.resumeAtMs} ms")
                is StartDecision.At -> if (decision.positionMs > 0) Log.i(TAG, "start at ${decision.positionMs} ms")
            }
            if (decision is StartDecision.Ask) resumeAsk = ResumeAsk(decision.resumeAtMs)
            if (decision is StartDecision.At && decision.positionMs > 0) lastGoodPositionMs = decision.positionMs
            if (nightMode) setNight(true, quiet = true)
            if (req.kind == PlayKind.EPISODE) {
                val next = safe { repo.nextEpisode(req) }
                if (gen == generation) nextRequest = next
            }
            if (req.kind == PlayKind.LIVE) loadLive(req)
        }
    }

    private fun resetItemState() {
        initialTracksApplied = false
        nextRequest = null
        nextCard = null
        cardDismissed = false
        resumeAsk = null
        pauseScreen = false
        error = null
        reconnecting = false
        retryAttempt = 0
        itemEverReady = false
        lastLoadErrorAt = 0
        positionMs = 0
        durationMs = request.durationHintMs
        bufferedMs = 0
        lastGoodPositionMs = 0
        buffering = true
        audioTracks = emptyList()
        textTracks = listOf(offItem(true))
        if (sleep?.endOfEpisode == true && !isLive) sleep = null
    }

    private fun closeAllOverlays() {
        panel = null
        controlsVisible = false
        infoVisible = false
        pauseScreen = false
        nextCard = null
        scrub = null
        tapSeek = null
    }

    private fun saveNow() {
        val p = player ?: return
        val req = request
        if (req.kind != PlayKind.MOVIE && req.kind != PlayKind.EPISODE) return
        if (resumeAsk != null || p.mediaItemCount == 0) return
        val dur = p.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return
        val pos = if (p.playbackState == Player.STATE_IDLE) lastGoodPositionMs else p.currentPosition
        if (pos <= 0) return
        PlayerScope.io.launch { runCatching { repo.saveProgress(req, pos, dur) } }
    }

    // ---------------------------------------------------------------- ticker

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = scope.launch {
            var n = 0
            while (isActive) {
                val p = player
                if (p != null) {
                    positionMs = p.currentPosition
                    val d = p.duration
                    durationMs = if (d != C.TIME_UNSET && d > 0) d else request.durationHintMs
                    bufferedMs = p.bufferedPosition
                    if (p.playbackState == Player.STATE_READY || p.playbackState == Player.STATE_BUFFERING) {
                        if (error == null && !reconnecting) lastGoodPositionMs = positionMs
                    }
                    val now = SystemClock.elapsedRealtime()
                    if (retryAttempt > 0 && p.isPlaying && readySince > 0 && now - readySince > 15_000) retryAttempt = 0
                    checkNextCard()
                    checkSleep()
                    if (n % 20 == 0 && p.isPlaying) saveNow()
                    if (n % 4 == 0) {
                        clockMs = System.currentTimeMillis()
                        if (statsVisible) statsLines = stats.lines(p)
                    }
                    val trouble = buffering && now - lastLoadErrorAt < 15_000
                    if (retryJob?.isActive != true && reconnecting != trouble) reconnecting = trouble
                }
                n++
                delay(250)
            }
        }
    }

    // ---------------------------------------------------------------- player events

    override fun onPlaybackStateChanged(state: Int) {
        buffering = state == Player.STATE_BUFFERING
        when (state) {
            Player.STATE_READY -> {
                readySince = SystemClock.elapsedRealtime()
                if (seekAt > 0) {
                    Log.i(TAG, "seek ready after ${readySince - seekAt} ms")
                    seekAt = 0
                }
                itemEverReady = true
                if (retryJob?.isActive != true) reconnecting = false
                lastLoadErrorAt = 0
            }
            Player.STATE_ENDED -> onEnded()
            else -> Unit
        }
    }

    override fun onRenderedFirstFrame() {
        if (startAt > 0) {
            Log.i(TAG, "first frame after ${SystemClock.elapsedRealtime() - startAt} ms")
            startAt = 0
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (fadeJob?.isActive != true) playing = playWhenReady
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        val p = player ?: return
        if (isPlaying && fadeJob?.isActive != true && p.volume < 1f) p.volume = 1f
    }

    override fun onPlayerError(e: PlaybackException) {
        val p = player ?: return
        Log.w(TAG, "playback error ${e.errorCodeName} for ${request.contentKey}")
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            p.seekToDefaultPosition()
            p.prepare()
            return
        }
        if (retryable(e)) scheduleRetry() else showError(friendly(e))
    }

    override fun onTracksChanged(tracks: Tracks) {
        rebuildTracks(tracks)
        if (!initialTracksApplied && tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO || it.type == C.TRACK_TYPE_VIDEO }) {
            initialTracksApplied = true
            applyInitialChoice()
        }
    }

    override fun onAudioSessionIdChanged(eventTime: AnalyticsListener.EventTime, audioSessionId: Int) {
        if (nightMode) night.set(true, audioSessionId)
    }

    override fun onLoadError(
        eventTime: AnalyticsListener.EventTime,
        loadEventInfo: LoadEventInfo,
        mediaLoadData: MediaLoadData,
        error: IOException,
        wasCanceled: Boolean,
    ) {
        if (wasCanceled) return
        lastLoadErrorAt = SystemClock.elapsedRealtime()
        // Class name and HTTP code only. The message can hold the stream URL.
        val code = (error as? HttpDataSource.InvalidResponseCodeException)?.responseCode
        Log.w(TAG, "load error ${error.javaClass.simpleName}${code?.let { " http $it" } ?: ""}, player retries")
    }

    private fun onEnded() {
        when (request.kind) {
            PlayKind.LIVE -> scheduleRetry()
            PlayKind.TRAILER -> exit()
            else -> {
                saveNow()
                val next = nextCard?.next ?: nextRequest
                when {
                    sleep?.endOfEpisode == true -> exit()
                    // Cancel on the card means stop here, not play on anyway.
                    cardDismissed -> exit()
                    next != null && settings.autoplayNext -> playNext()
                    nextCard != null -> Unit
                    else -> exit()
                }
            }
        }
    }

    // ---------------------------------------------------------------- errors and reconnect

    private fun retryable(e: PlaybackException): Boolean {
        val c = e.errorCode
        if (c == PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED || c == PlaybackException.ERROR_CODE_IO_NO_PERMISSION) return false
        if (c == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND) return isLive
        if (c in 2000..2999) return true
        if (c == PlaybackException.ERROR_CODE_TIMEOUT) return true
        if (isLive && (c in 3000..3999 || c == PlaybackException.ERROR_CODE_UNSPECIFIED)) return true
        return false
    }

    private fun scheduleRetry() {
        val now = SystemClock.elapsedRealtime()
        if (retryAttempt == 0) retryStartedAt = now
        // A stream that never started gets less patience than one that dropped mid way.
        val limit = if (itemEverReady) RETRY_LIMIT_MS else FIRST_START_LIMIT_MS
        if (now - retryStartedAt > limit) {
            reconnecting = false
            showError(if (itemEverReady) "The connection was lost." else "This stream could not be reached.")
            return
        }
        reconnecting = true
        val wait = BACKOFF_MS[retryAttempt.coerceAtMost(BACKOFF_MS.size - 1)]
        retryAttempt++
        Log.i(TAG, "reconnect attempt $retryAttempt in ${wait}ms")
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(wait)
            val p = player ?: return@launch
            if (isLive) p.seekToDefaultPosition() else p.seekTo(lastGoodPositionMs)
            p.prepare()
        }
    }

    private fun showError(message: String) {
        error = message
        reconnecting = false
        controlsVisible = false
        panel = null
    }

    private fun friendly(e: PlaybackException): String = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "This title was not found on the server."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES -> "This device cannot play this video format."
        in 3000..3999 -> "This file could not be read."
        else -> "Something went wrong while playing."
    }

    private fun retryAfterError() {
        error = null
        retryAttempt = 0
        val decision = if (isLive) null else StartDecision.At(lastGoodPositionMs)
        startItem(request, decision)
    }

    // ---------------------------------------------------------------- tracks

    private fun offItem(selected: Boolean) = TrackItem("Off", null, selected, null, -1)

    private fun rebuildTracks(tracks: Tracks) {
        val audio = ArrayList<Pair<Tracks.Group, Int>>()
        val text = ArrayList<Pair<Tracks.Group, Int>>()
        for (g in tracks.groups) {
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                when (g.type) {
                    C.TRACK_TYPE_AUDIO -> audio += g to i
                    C.TRACK_TYPE_TEXT -> text += g to i
                }
            }
        }
        val aLabels = TrackNames.audioLabels(
            audio.map { (g, i) -> g.getTrackFormat(i).let { TrackNames.AudioFacts(it.language, it.label, it.channelCount, it.sampleMimeType) } },
            trackDefaults.originalLanguage,
        )
        val tLabels = TrackNames.subtitleLabels(
            text.map { (g, i) ->
                val f = g.getTrackFormat(i)
                TrackNames.TextFacts(
                    language = f.language,
                    label = f.label,
                    forced = f.selectionFlags and C.SELECTION_FLAG_FORCED != 0,
                    closedCaptions = f.sampleMimeType == MimeTypes.APPLICATION_CEA608 ||
                        f.sampleMimeType == MimeTypes.APPLICATION_CEA708 ||
                        f.roleFlags and C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND != 0,
                )
            },
        )
        audioTracks = audio.mapIndexed { k, (g, i) ->
            TrackItem(aLabels[k], TrackNames.normalize(g.getTrackFormat(i).language), g.isTrackSelected(i), g, i)
        }
        val textItems = text.mapIndexed { k, (g, i) ->
            TrackItem(tLabels[k], TrackNames.normalize(g.getTrackFormat(i).language), g.isTrackSelected(i), g, i)
        }
        textTracks = listOf(offItem(textItems.none { it.selected })) + textItems
    }

    private fun applyStartTrackParams(p: ExoPlayer) {
        val lang = TrackPick.preferredAudioLanguage(trackChoice, trackDefaults)
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverrides()
            .setPreferredAudioLanguage(lang)
            .setPreferredTextLanguage(null)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    private fun applyInitialChoice() {
        val p = player ?: return
        val choice = trackChoice
        val audio = audioTracks
        val texts = textTracks.drop(1)
        val builder = p.trackSelectionParameters.buildUpon()
        var audioPick = audio.firstOrNull { it.selected }
        if (choice != null) {
            val i = TrackPick.bestMatch(audio.map { TrackRef(it.language, it.label) }, choice.audioLanguage, choice.audioLabel)
            if (i >= 0) {
                audioPick = audio[i]
                if (!audio[i].selected) builder.setOverrideForType(TrackSelectionOverride(audio[i].group!!.mediaTrackGroup, audio[i].index))
            }
        }
        val subIndex = if (choice != null) {
            if (choice.subtitlesOff) -1
            else TrackPick.bestMatch(texts.map { TrackRef(it.language, it.label) }, choice.subtitleLanguage, choice.subtitleLabel)
        } else {
            TrackPick.subtitleLanguage(null, trackDefaults, audioPick?.language)
                ?.let { TrackPick.bestMatch(texts.map { t -> TrackRef(t.language, t.label) }, it, null) } ?: -1
        }
        if (subIndex >= 0) {
            val t = texts[subIndex]
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(t.group!!.mediaTrackGroup, t.index))
        }
        p.trackSelectionParameters = builder.build()
        Log.i(TAG, "tracks: ${audio.size} audio, ${texts.size} subtitles, start audio=${audioPick?.label} sub=${texts.getOrNull(subIndex)?.label ?: "off"}")
    }

    fun selectAudio(i: Int) {
        val p = player ?: return
        val t = audioTracks.getOrNull(i) ?: return
        val g = t.group ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(g.mediaTrackGroup, t.index))
            .build()
        audioTracks = audioTracks.mapIndexed { k, it -> it.copy(selected = k == i) }
        rememberTracks()
    }

    fun selectText(i: Int) {
        val p = player ?: return
        val t = textTracks.getOrNull(i) ?: return
        val b = p.trackSelectionParameters.buildUpon()
        if (t.group == null) {
            b.clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            b.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .setOverrideForType(TrackSelectionOverride(t.group.mediaTrackGroup, t.index))
        }
        p.trackSelectionParameters = b.build()
        textTracks = textTracks.mapIndexed { k, it -> it.copy(selected = k == i) }
        rememberTracks()
    }

    private fun rememberTracks() {
        if (request.kind == PlayKind.LIVE || request.kind == PlayKind.TRAILER) return
        val a = audioTracks.firstOrNull { it.selected }
        val t = textTracks.firstOrNull { it.selected && it.group != null }
        val choice = TrackChoice(
            audioLanguage = a?.language,
            audioLabel = a?.label,
            subtitleLanguage = t?.language,
            subtitleLabel = t?.label,
            subtitlesOff = t == null,
        )
        trackChoice = choice
        val req = request
        Log.i(TAG, "track choice saved: audio=${a?.label} sub=${t?.label ?: "off"}")
        PlayerScope.io.launch { runCatching { repo.saveTrackChoice(req, choice) } }
    }

    // ---------------------------------------------------------------- play and pause

    fun togglePlay() {
        if (player == null || resumeAsk != null) return
        if (playing) pauseSmooth() else resumeSmooth()
    }

    private fun pauseSmooth() {
        val p = player ?: return
        playing = false
        flash = Flash(paused = true, serial = ++serial)
        fadeJob?.cancel()
        fadeJob = scope.launch {
            fadeVolume(p, p.volume, 0f, FADE_MS)
            p.pause()
            saveNow()
        }
        if (!isLive) {
            controlsVisible = true
            controlsRow = ControlsRow.TIMELINE
        }
        restartPauseIdle()
    }

    private fun resumeSmooth() {
        val p = player ?: return
        playing = true
        flash = Flash(paused = false, serial = ++serial)
        pauseScreen = false
        pauseIdleJob?.cancel()
        fadeJob?.cancel()
        p.volume = 0f
        p.play()
        fadeJob = scope.launch { fadeVolume(p, 0f, 1f, FADE_MS) }
        if (controlsVisible) bumpHide()
    }

    private suspend fun fadeVolume(p: ExoPlayer, from: Float, to: Float, ms: Long) {
        val steps = 10
        for (s in 1..steps) {
            p.volume = from + (to - from) * s / steps
            delay(ms / steps)
        }
    }

    private fun restartPauseIdle() {
        pauseIdleJob?.cancel()
        if (playing || isLive) return
        pauseIdleJob = scope.launch {
            delay(PAUSE_SCREEN_MS)
            if (!playing && panel == null && resumeAsk == null && error == null && scrub == null) {
                pauseScreen = true
                controlsVisible = false
                infoVisible = false
            }
        }
    }

    // ---------------------------------------------------------------- controls visibility

    private fun showControls(row: ControlsRow = ControlsRow.TIMELINE) {
        controlsVisible = true
        controlsRow = row
        infoVisible = false
        bumpHide()
    }

    private fun hideControls() {
        controlsVisible = false
        hideJob?.cancel()
    }

    private fun bumpHide() {
        hideJob?.cancel()
        hideJob = scope.launch {
            while (true) {
                delay(CONTROLS_HIDE_MS)
                if (scrub == null && stacker.count == 0 && playing) {
                    controlsVisible = false
                    break
                }
            }
        }
    }

    private fun showInfo() {
        infoVisible = true
        infoJob?.cancel()
        infoJob = scope.launch {
            delay(INFO_HIDE_MS)
            infoVisible = false
        }
    }

    fun controlButtons(): List<ControlButton> = buildList {
        add(ControlButton.PLAY_PAUSE)
        add(ControlButton.TRACKS)
        if (hasNext) add(ControlButton.NEXT)
        add(ControlButton.SPEED)
        add(ControlButton.MORE)
    }

    private fun activateButton() {
        when (controlButtons().getOrNull(buttonIndex)) {
            ControlButton.PLAY_PAUSE -> togglePlay()
            ControlButton.TRACKS -> openTracks()
            ControlButton.NEXT -> playNext()
            ControlButton.SPEED -> openMenu(MenuPage.SPEED)
            ControlButton.MORE -> openMenu()
            null -> Unit
        }
        if (controlsVisible) bumpHide()
    }

    // ---------------------------------------------------------------- seeking

    private fun seekTo(target: Long, fast: Boolean = false) {
        val p = player ?: return
        if (isLive || !p.isCurrentMediaItemSeekable) return
        val max = if (durationMs > 0) (durationMs - 1_000).coerceAtLeast(0) else Long.MAX_VALUE
        p.setSeekParameters(if (fast) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT)
        val t = target.coerceIn(0, max)
        Log.i(TAG, "seek ${TimeText.clock(p.currentPosition)} -> ${TimeText.clock(t)}${if (fast) " (scrub)" else ""}")
        p.seekTo(t)
        seekAt = SystemClock.elapsedRealtime()
        positionMs = t
        lastGoodPositionMs = t
        if (nextCard != null && durationMs - t > 32_000) {
            nextCard = null
            countdownJob?.cancel()
        }
        if (durationMs - t > 32_000) cardDismissed = false
    }

    private fun seekBy(delta: Long) {
        val p = player ?: return
        seekTo(p.currentPosition + delta)
    }

    private fun onSeekDown(code: Int, dir: Int, e: KeyEvent) {
        if (isLive) {
            if (e.repeatCount == 0) showBanner()
            return
        }
        if (ignoreUntilUp == code) return
        if (e.repeatCount == 0) {
            press = Press(code, e.downTime)
            holdJob?.cancel()
            holdJob = scope.launch {
                delay(SeekTiming.HOLD_THRESHOLD_MS)
                if (press?.code == code && scrub == null) startScrub(dir)
            }
        } else {
            if (press == null) press = Press(code, e.downTime)
            if (scrub == null && PressClassifier.classify(e.downTime, e.eventTime, e.repeatCount) == PressKind.HOLD) {
                holdJob?.cancel()
                startScrub(dir)
            }
        }
    }

    private fun onSeekUp(code: Int, dir: Int) {
        if (ignoreUntilUp == code) {
            ignoreUntilUp = null
            return
        }
        val pr = press ?: return
        if (pr.code != code) return
        holdJob?.cancel()
        press = null
        if (scrub != null) commitScrub() else tap(dir)
    }

    private fun tap(dir: Int) {
        val p = player ?: return
        if (!p.isCurrentMediaItemSeekable && durationMs <= 0) return
        stacker.tap(dir, SystemClock.uptimeMillis())?.let { seekBy(it) }
        pendingSeekMs = stacker.pendingDeltaMs
        tapSeek = TapSeekUi(dir, stacker.label(), ++serial)
        showControls()
        tapJob?.cancel()
        tapJob = scope.launch {
            delay(SeekTiming.STACK_WINDOW_MS)
            stacker.due(SystemClock.uptimeMillis())?.let { seekBy(it) }
            pendingSeekMs = 0
            delay(TAP_LINGER_MS)
            tapSeek = null
        }
    }

    private fun startScrub(dir: Int) {
        val p = player ?: return
        tapJob?.cancel()
        tapSeek = null
        stacker.flush()?.let { seekBy(it) }
        pendingSeekMs = 0
        val start = p.currentPosition
        scrubStartedAt = SystemClock.uptimeMillis()
        scrub = ScrubUi(dir, start, start, ScrubMath.speedAt(0))
        showControls()
        Log.i(TAG, "scrub start at ${TimeText.clock(start)}")
        scrubJob?.cancel()
        scrubJob = scope.launch {
            while (isActive) {
                val held = SystemClock.uptimeMillis() - scrubStartedAt
                scrub = scrub?.copy(
                    targetMs = ScrubMath.target(start, dir, held, durationMs),
                    speed = ScrubMath.speedAt(held),
                ) ?: break
                delay(33)
            }
        }
    }

    private fun commitScrub() {
        scrubJob?.cancel()
        val s = scrub ?: return
        scrub = null
        Log.i(TAG, "scrub release after ${SystemClock.uptimeMillis() - scrubStartedAt} ms at ${s.speed}x")
        seekTo(s.targetMs, fast = true)
        bumpHide()
    }

    private fun cancelScrub() {
        scrubJob?.cancel()
        Log.i(TAG, "scrub cancelled")
        holdJob?.cancel()
        ignoreUntilUp = press?.code
        press = null
        scrub = null
        bumpHide()
    }

    // ---------------------------------------------------------------- next episode

    private fun checkNextCard() {
        if (request.kind != PlayKind.EPISODE) return
        val next = nextRequest ?: return
        if (!settings.nextEpisodeCard || sleep?.endOfEpisode == true) return
        if (nextCard != null || cardDismissed || resumeAsk != null || error != null) return
        if (durationMs <= 0 || positionMs <= 0) return
        if (durationMs - positionMs > NEXT_CARD_MS) return
        nextCard = NextCard(next, NEXT_COUNTDOWN_S, 0, countdown = settings.autoplayNext)
        controlsVisible = false
        infoVisible = false
        if (settings.autoplayNext) startCountdown()
    }

    private fun startCountdown() {
        countdownJob?.cancel()
        countdownJob = scope.launch {
            while (isActive) {
                delay(1_000)
                val card = nextCard ?: break
                if (player?.isPlaying != true) continue
                val left = card.secondsLeft - 1
                if (left <= 0) {
                    playNext()
                    break
                }
                nextCard = card.copy(secondsLeft = left)
            }
        }
    }

    fun playNext() {
        val next = nextCard?.next ?: nextRequest ?: return
        countdownJob?.cancel()
        nextCard = null
        closeAllOverlays()
        val req = if (next.startPositionMs == PlayRequest.START_ASK) next.copy(startPositionMs = PlayRequest.START_RESUME) else next
        startItem(req)
    }

    private fun dismissCard() {
        countdownJob?.cancel()
        nextCard = null
        cardDismissed = true
    }

    // ---------------------------------------------------------------- sleep, speed, night, stats

    private fun checkSleep() {
        val ends = sleep?.endsAtMs ?: return
        if (System.currentTimeMillis() < ends) return
        sleep = null
        val p = player ?: return
        Log.i(TAG, "sleep timer fired")
        fadeJob?.cancel()
        fadeJob = scope.launch {
            fadeVolume(p, p.volume, 0f, 1_500)
            p.pause()
            exit()
        }
    }

    private fun setSleep(minutes: Int?) {
        sleep = when (minutes) {
            null -> null
            -1 -> SleepTimer(if (request.kind == PlayKind.EPISODE) "End of episode" else "End of movie", null, true)
            else -> SleepTimer("$minutes minutes", System.currentTimeMillis() + minutes * 60_000L, false)
        }
        showToast(sleep?.let { if (it.endOfEpisode) "Sleep at the end" else "Sleep in ${it.label}" } ?: "Sleep timer off")
    }

    private fun applySpeed(s: Float) {
        speed = s
        player?.setPlaybackSpeed(s)
        showToast("Speed ${speedLabel(s)}")
    }

    private fun setNight(on: Boolean, quiet: Boolean = false) {
        val p = player
        val ok = p != null && night.set(on, p.audioSessionId)
        nightMode = on && ok
        if (quiet) return
        when {
            on && !ok -> showToast("Night mode is not supported on this device")
            on && stats.isPassthrough -> showToast("Night mode on. It cannot change Dolby audio sent to the soundbar")
            on -> showToast("Night mode on")
            else -> showToast("Night mode off")
        }
    }

    private fun toggleStats() {
        statsVisible = !statsVisible
        player?.let { statsLines = stats.lines(it) }
    }

    private fun showToast(text: String) {
        toast = text
        toastJob?.cancel()
        toastJob = scope.launch {
            delay(TOAST_MS)
            toast = null
        }
    }

    // ---------------------------------------------------------------- live

    private suspend fun loadLive(req: PlayRequest) {
        if (channels.isEmpty() || channels.none { it.streamId == req.streamId }) {
            channels = safe { repo.liveChannels(req) }.orEmpty()
        }
        channelIndex = channels.indexOfFirst { it.streamId == req.streamId }
        bannerIndex = -1
        showBanner()
        PlayerScope.io.launch { runCatching { repo.saveLastChannel(req.streamId) } }
        loadNowNext(req.streamId)
    }

    private fun loadNowNext(streamId: Long) {
        if (guideData.containsKey(streamId)) return
        scope.launch {
            val nn = safe { repo.nowNext(streamId) } ?: NowNext(null, null)
            guideData[streamId] = nn
        }
    }

    private fun showBanner() {
        bannerVisible = true
        bannerJob?.cancel()
        bannerJob = scope.launch {
            delay(BANNER_HIDE_MS)
            if (switchJob?.isActive != true) {
                bannerVisible = false
                bannerIndex = -1
            }
        }
    }

    /** Up is the next channel, like channel up on a TV remote. */
    private fun stepChannel(delta: Int) {
        if (channels.isEmpty()) return
        val from = if (bannerIndex >= 0) bannerIndex else channelIndex.coerceAtLeast(0)
        val to = (from + delta).mod(channels.size)
        bannerIndex = to
        loadNowNext(channels[to].streamId)
        showBanner()
        switchJob?.cancel()
        switchJob = scope.launch {
            delay(CHANNEL_SETTLE_MS)
            switchToChannel(to)
        }
    }

    private fun switchToChannel(index: Int) {
        val ch = channels.getOrNull(index) ?: return
        if (index == channelIndex && player?.playbackState != Player.STATE_IDLE) {
            bannerIndex = -1
            return
        }
        // Stop now, before the new address is even known.
        player?.stop()
        scope.launch {
            val req = safe { repo.liveRequest(ch.streamId) } ?: request.copy(
                contentKey = "live:${ch.streamId}",
                streamId = ch.streamId,
                title = ch.name,
                liveCategoryId = ch.categoryId,
                directUrl = null,
            )
            channelIndex = index
            bannerIndex = -1
            startItem(req)
        }
    }

    private fun currentChannelIndexForGuide(): Int =
        (if (bannerIndex >= 0) bannerIndex else channelIndex).coerceIn(0, (channels.size - 1).coerceAtLeast(0))

    private fun openGuide() {
        if (channels.isEmpty()) {
            showBanner()
            return
        }
        val i = currentChannelIndexForGuide()
        panel = Panel.Guide(i)
        prefetchGuide(i)
    }

    private fun prefetchGuide(center: Int) {
        val from = (center - 6).coerceAtLeast(0)
        val to = (center + 10).coerceAtMost(channels.size - 1)
        for (k in from..to) loadNowNext(channels[k].streamId)
    }

    // ---------------------------------------------------------------- panels

    private fun openTracks(subtitles: Boolean = false) {
        val a = audioTracks.indexOfFirst { it.selected }.coerceAtLeast(0)
        val t = textTracks.indexOfFirst { it.selected }.coerceAtLeast(0)
        val column = if (subtitles || audioTracks.size <= 1) 1 else 0
        panel = Panel.Tracks(column, a, t)
        controlsVisible = false
        infoVisible = false
    }

    fun menuItems(): List<MenuItem> = buildList {
        if (isLive) add(MenuItem.TRACKS)
        if (!isLive) add(MenuItem.SPEED)
        add(MenuItem.SLEEP)
        add(MenuItem.NIGHT)
        add(MenuItem.STATS)
        if (request.kind != PlayKind.TRAILER) add(MenuItem.REPORT)
    }

    fun menuValue(item: MenuItem): String = when (item) {
        MenuItem.TRACKS -> audioTracks.firstOrNull { it.selected }?.label ?: ""
        MenuItem.SPEED -> speedLabel(speed)
        MenuItem.SLEEP -> sleep?.label ?: "Off"
        MenuItem.NIGHT -> if (nightMode) "On" else "Off"
        MenuItem.STATS -> if (statsVisible) "On" else "Off"
        MenuItem.REPORT -> ""
    }

    /** Rows of a menu sub page, in order. */
    fun menuRows(page: MenuPage): List<String> = when (page) {
        MenuPage.MAIN -> menuItems().map { it.name }
        MenuPage.SPEED -> SPEEDS.map { speedLabel(it) }
        MenuPage.SLEEP -> buildList {
            add("Off")
            SLEEP_MINUTES.forEach { add("$it minutes") }
            if (!isLive) add(if (request.kind == PlayKind.EPISODE) "End of episode" else "End of movie")
        }
        MenuPage.REPORT -> REPORT_REASONS
    }

    private fun openMenu(page: MenuPage = MenuPage.MAIN) {
        val index = when (page) {
            MenuPage.SPEED -> SPEEDS.indexOf(speed).coerceAtLeast(0)
            MenuPage.SLEEP -> sleepRowIndex()
            else -> 0
        }
        panel = Panel.Menu(page, index)
        controlsVisible = false
        infoVisible = false
    }

    private fun sleepRowIndex(): Int {
        val s = sleep ?: return 0
        if (s.endOfEpisode) return SLEEP_MINUTES.size + 1
        return SLEEP_MINUTES.indexOfFirst { "$it minutes" == s.label }.let { if (it >= 0) it + 1 else 0 }
    }

    private fun onMenuKey(m: Panel.Menu, code: Int) {
        val rows = menuRows(m.page)
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> panel = m.copy(index = (m.index - 1).coerceAtLeast(0))
            KeyEvent.KEYCODE_DPAD_DOWN -> panel = m.copy(index = (m.index + 1).coerceAtMost(rows.size - 1))
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE ->
                if (m.page == MenuPage.MAIN) {
                    if (code != KeyEvent.KEYCODE_DPAD_LEFT) panel = null
                } else {
                    val back = when (m.page) {
                        MenuPage.SPEED -> MenuItem.SPEED
                        MenuPage.SLEEP -> MenuItem.SLEEP
                        else -> MenuItem.REPORT
                    }
                    panel = Panel.Menu(MenuPage.MAIN, menuItems().indexOf(back).coerceAtLeast(0))
                }
            KeyEvent.KEYCODE_MENU -> panel = null
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_RIGHT ->
                menuSelect(m, code == KeyEvent.KEYCODE_DPAD_RIGHT)
        }
    }

    private fun menuSelect(m: Panel.Menu, viaRight: Boolean) {
        when (m.page) {
            MenuPage.MAIN -> when (menuItems().getOrNull(m.index)) {
                MenuItem.TRACKS -> openTracks()
                MenuItem.SPEED -> openMenu(MenuPage.SPEED)
                MenuItem.SLEEP -> openMenu(MenuPage.SLEEP)
                MenuItem.REPORT -> openMenu(MenuPage.REPORT)
                MenuItem.NIGHT -> if (!viaRight) setNight(!nightMode)
                MenuItem.STATS -> if (!viaRight) {
                    toggleStats()
                    panel = null
                }
                null -> Unit
            }
            MenuPage.SPEED -> if (!viaRight) {
                applySpeed(SPEEDS[m.index])
                panel = null
            }
            MenuPage.SLEEP -> if (!viaRight) {
                setSleep(
                    when {
                        m.index == 0 -> null
                        m.index <= SLEEP_MINUTES.size -> SLEEP_MINUTES[m.index - 1]
                        else -> -1
                    },
                )
                panel = null
            }
            MenuPage.REPORT -> if (!viaRight) {
                val reason = REPORT_REASONS[m.index]
                val req = request
                PlayerScope.io.launch { runCatching { repo.reportProblem(req, reason) } }
                showToast("Thanks. The problem is noted.")
                panel = null
            }
        }
    }

    private fun onTracksKey(t: Panel.Tracks, code: Int) {
        val aMax = (audioTracks.size - 1).coerceAtLeast(0)
        val tMax = (textTracks.size - 1).coerceAtLeast(0)
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> panel = if (t.column == 0) t.copy(audioIndex = (t.audioIndex - 1).coerceAtLeast(0))
            else t.copy(textIndex = (t.textIndex - 1).coerceAtLeast(0))
            KeyEvent.KEYCODE_DPAD_DOWN -> panel = if (t.column == 0) t.copy(audioIndex = (t.audioIndex + 1).coerceAtMost(aMax))
            else t.copy(textIndex = (t.textIndex + 1).coerceAtMost(tMax))
            KeyEvent.KEYCODE_DPAD_LEFT -> if (audioTracks.isNotEmpty()) panel = t.copy(column = 0)
            KeyEvent.KEYCODE_DPAD_RIGHT -> panel = t.copy(column = 1)
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER ->
                if (t.column == 0) selectAudio(t.audioIndex) else selectText(t.textIndex)
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_CAPTIONS -> panel = null
        }
    }

    private fun onGuideKey(g: Panel.Guide, code: Int) {
        val max = (channels.size - 1).coerceAtLeast(0)
        when (code) {
            KeyEvent.KEYCODE_DPAD_UP -> {
                val i = (g.index - 1).coerceAtLeast(0)
                panel = g.copy(index = i)
                prefetchGuide(i)
            }
            KeyEvent.KEYCODE_DPAD_DOWN -> {
                val i = (g.index + 1).coerceAtMost(max)
                panel = g.copy(index = i)
                prefetchGuide(i)
            }
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                panel = null
                switchJob?.cancel()
                bannerIndex = g.index
                showBanner()
                switchToChannel(g.index)
            }
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_DPAD_LEFT -> panel = null
        }
    }

    // ---------------------------------------------------------------- keys

    /** Returns true when the key was used. Volume and other system keys pass through. */
    fun onKey(e: KeyEvent): Boolean {
        val code = e.keyCode
        if (code !in HANDLED_KEYS) return false
        when (e.action) {
            KeyEvent.ACTION_DOWN -> onDown(code, e)
            KeyEvent.ACTION_UP -> seekDir(code)?.let { onSeekUp(code, it) } ?: run { if (ignoreUntilUp == code) ignoreUntilUp = null }
        }
        return true
    }

    private fun seekDir(code: Int): Int? = when (code) {
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> -1
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> 1
        else -> null
    }

    private fun isOk(code: Int) = code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER
    private fun isBack(code: Int) = code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_ESCAPE
    private fun isPlayPause(code: Int) = code == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE || code == KeyEvent.KEYCODE_MEDIA_PLAY ||
        code == KeyEvent.KEYCODE_MEDIA_PAUSE || code == KeyEvent.KEYCODE_SPACE

    private fun onDown(code: Int, e: KeyEvent) {
        val repeat = e.repeatCount > 0
        if (!playing && !isLive) restartPauseIdle()

        error?.let {
            if (repeat) return
            if (isOk(code)) retryAfterError() else if (isBack(code)) exit()
            return
        }
        resumeAsk?.let { ask ->
            if (repeat) return
            when {
                code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_DPAD_DOWN ->
                    resumeAsk = ask.copy(focus = 1 - ask.focus)
                isOk(code) -> chooseResume(ask.focus == 0)
                isBack(code) -> exit()
                isPlayPause(code) -> chooseResume(true)
            }
            return
        }
        if (pauseScreen) {
            if (repeat) return
            pauseScreen = false
            ignoreUntilUp = code
            if (isPlayPause(code)) resumeSmooth() else showControls()
            restartPauseIdle()
            return
        }
        when (val p = panel) {
            is Panel.Tracks -> { onTracksKey(p, code); return }
            is Panel.Menu -> { onMenuKey(p, code); return }
            is Panel.Guide -> { onGuideKey(p, code); return }
            null -> Unit
        }
        nextCard?.let { card ->
            if (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (!repeat) nextCard = card.copy(focus = if (code == KeyEvent.KEYCODE_DPAD_LEFT) 0 else 1)
                return
            }
            if (isOk(code)) {
                if (!repeat) { if (card.focus == 0) playNext() else dismissCard() }
                return
            }
            if (isBack(code)) {
                if (!repeat) dismissCard()
                return
            }
        }
        if (scrub != null) {
            if (isBack(code) && !repeat) cancelScrub()
            else seekDir(code)?.let { onSeekDown(code, it, e) }
            return
        }
        if (isLive) onLiveDown(code, e) else onVodDown(code, e)
    }

    private fun chooseResume(resume: Boolean) {
        val p = player ?: return
        resumeAsk = null
        if (!resume) {
            p.seekTo(0)
            lastGoodPositionMs = 0
        }
        p.volume = 1f
        p.play()
        playing = true
    }

    private fun onVodDown(code: Int, e: KeyEvent) {
        val repeat = e.repeatCount > 0
        when {
            isOk(code) -> {
                if (repeat) return
                when {
                    !controlsVisible -> showControls()
                    controlsRow == ControlsRow.TIMELINE -> hideControls()
                    else -> activateButton()
                }
            }
            code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT -> {
                if (controlsVisible && controlsRow == ControlsRow.BUTTONS) {
                    val n = controlButtons().size
                    buttonIndex = (buttonIndex + if (code == KeyEvent.KEYCODE_DPAD_LEFT) -1 else 1).coerceIn(0, n - 1)
                    bumpHide()
                } else {
                    onSeekDown(code, seekDir(code)!!, e)
                }
            }
            code == KeyEvent.KEYCODE_MEDIA_REWIND || code == KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> onSeekDown(code, seekDir(code)!!, e)
            code == KeyEvent.KEYCODE_DPAD_UP -> {
                if (repeat) return
                when {
                    controlsVisible && controlsRow == ControlsRow.BUTTONS -> {
                        controlsRow = ControlsRow.TIMELINE
                        bumpHide()
                    }
                    controlsVisible -> {
                        hideControls()
                        showInfo()
                    }
                    infoVisible -> infoVisible = false
                    else -> showInfo()
                }
            }
            code == KeyEvent.KEYCODE_DPAD_DOWN -> {
                if (repeat) return
                when {
                    controlsVisible && controlsRow == ControlsRow.TIMELINE -> {
                        controlsRow = ControlsRow.BUTTONS
                        buttonIndex = 0
                        bumpHide()
                    }
                    controlsVisible -> bumpHide()
                    else -> openTracks()
                }
            }
            code == KeyEvent.KEYCODE_MENU -> if (!repeat) openMenu()
            code == KeyEvent.KEYCODE_CAPTIONS -> if (!repeat) openTracks(subtitles = true)
            code == KeyEvent.KEYCODE_INFO -> if (!repeat) showInfo()
            code == KeyEvent.KEYCODE_MEDIA_NEXT -> if (!repeat && hasNext) playNext()
            code == KeyEvent.KEYCODE_MEDIA_PLAY -> if (!repeat && !playing) resumeSmooth()
            code == KeyEvent.KEYCODE_MEDIA_PAUSE -> if (!repeat && playing) pauseSmooth()
            isPlayPause(code) -> if (!repeat) togglePlay()
            code == KeyEvent.KEYCODE_MEDIA_STOP -> if (!repeat) exit()
            isBack(code) -> if (!repeat) back()
        }
    }

    private fun onLiveDown(code: Int, e: KeyEvent) {
        val repeat = e.repeatCount > 0
        when {
            isOk(code) -> if (!repeat) openGuide()
            code == KeyEvent.KEYCODE_DPAD_UP || code == KeyEvent.KEYCODE_CHANNEL_UP -> stepChannel(+1)
            code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_CHANNEL_DOWN -> stepChannel(-1)
            seekDir(code) != null -> if (!repeat) showBanner()
            code == KeyEvent.KEYCODE_MENU -> if (!repeat) openMenu()
            code == KeyEvent.KEYCODE_CAPTIONS -> if (!repeat) openTracks(subtitles = true)
            code == KeyEvent.KEYCODE_INFO || code == KeyEvent.KEYCODE_GUIDE -> if (!repeat) openGuide()
            code == KeyEvent.KEYCODE_MEDIA_PLAY -> if (!repeat && !playing) resumeSmooth()
            code == KeyEvent.KEYCODE_MEDIA_PAUSE -> if (!repeat && playing) pauseSmooth()
            isPlayPause(code) -> if (!repeat) togglePlay()
            code == KeyEvent.KEYCODE_MEDIA_STOP -> if (!repeat) exit()
            isBack(code) -> if (!repeat) {
                when {
                    switchJob?.isActive == true -> {
                        switchJob?.cancel()
                        bannerIndex = -1
                        bannerVisible = false
                    }
                    bannerVisible -> {
                        bannerVisible = false
                        bannerIndex = -1
                    }
                    statsVisible -> statsVisible = false
                    else -> exit()
                }
            }
        }
    }

    /** Back closes the topmost thing on screen, otherwise leaves the player. */
    private fun back() {
        when {
            stacker.count > 0 -> {
                // Back drops a tap stack that has not landed yet.
                tapJob?.cancel()
                stacker.flush()
                pendingSeekMs = 0
                tapSeek = null
            }
            infoVisible -> infoVisible = false
            controlsVisible -> hideControls()
            statsVisible -> statsVisible = false
            else -> exit()
        }
    }

    private suspend fun <T> safe(block: suspend () -> T): T? = try {
        block()
    } catch (c: CancellationException) {
        throw c
    } catch (t: Throwable) {
        Log.w(TAG, "repository call failed: ${t.javaClass.simpleName}")
        null
    }

    companion object {
        private const val TAG = "AkashPlayer"
        const val FADE_MS = 150L
        const val CONTROLS_HIDE_MS = 4_000L
        const val INFO_HIDE_MS = 5_000L
        const val BANNER_HIDE_MS = 5_000L
        const val PAUSE_SCREEN_MS = 10_000L
        const val TAP_LINGER_MS = 450L
        const val NEXT_CARD_MS = 30_000L
        const val NEXT_COUNTDOWN_S = 10
        const val CHANNEL_SETTLE_MS = 650L
        const val TOAST_MS = 2_500L
        const val RETRY_LIMIT_MS = 65_000L
        const val FIRST_START_LIMIT_MS = 20_000L
        val BACKOFF_MS = longArrayOf(1_000, 2_000, 4_000, 8_000)

        private val HANDLED_KEYS = setOf(
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER,
            KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SPACE,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_PLAY, KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_REWIND, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_STOP, KeyEvent.KEYCODE_CHANNEL_UP, KeyEvent.KEYCODE_CHANNEL_DOWN,
            KeyEvent.KEYCODE_CAPTIONS, KeyEvent.KEYCODE_INFO, KeyEvent.KEYCODE_GUIDE,
        )
    }
}
