package com.akashtv.player

import androidx.media3.common.Tracks

/** Which row of the controls has focus. */
enum class ControlsRow { TIMELINE, BUTTONS }

enum class ControlButton(val label: String) {
    PLAY_PAUSE("Pause"),
    TRACKS("Audio & Subtitles"),
    NEXT("Next Episode"),
    SPEED("Speed"),
    MORE("More"),
}

enum class MenuPage { MAIN, SPEED, SLEEP, REPORT }

enum class MenuItem { TRACKS, SPEED, SLEEP, NIGHT, STATS, REPORT }

/** Side panels. Only one is open at a time. */
sealed interface Panel {
    /** [column] 0 is audio, 1 is subtitles. The indexes are the focused rows. */
    data class Tracks(val column: Int, val audioIndex: Int, val textIndex: Int) : Panel
    data class Menu(val page: MenuPage, val index: Int) : Panel
    data class Guide(val index: Int) : Panel
}

data class ResumeAsk(val resumeAtMs: Long, val focus: Int = 0)

data class NextCard(
    val next: PlayRequest,
    val secondsLeft: Int,
    val focus: Int = 0,
    /** False when autoplay is off. The card then waits for the viewer. */
    val countdown: Boolean,
)

data class TapSeekUi(val direction: Int, val label: String, val serial: Int)

data class ScrubUi(val direction: Int, val startMs: Long, val targetMs: Long, val speed: Int)

data class Flash(val paused: Boolean, val serial: Int)

data class SleepTimer(val label: String, val endsAtMs: Long?, val endOfEpisode: Boolean)

/** One row in the audio or subtitle column. The "Off" row has no group. */
data class TrackItem(
    val label: String,
    val language: String?,
    val selected: Boolean,
    val group: Tracks.Group?,
    val index: Int,
)

val SPEEDS = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
val SLEEP_MINUTES = listOf(15, 30, 60, 90)
val REPORT_REASONS = listOf(
    "Video does not play",
    "Picture freezes or stutters",
    "Sound is out of sync",
    "Wrong audio or subtitles",
    "Wrong title or poster",
    "Poor picture quality",
)

fun speedLabel(speed: Float): String = when (speed) {
    1f -> "Normal"
    else -> (if (speed == speed.toInt().toFloat()) speed.toInt().toString() else speed.toString()) + "x"
}
