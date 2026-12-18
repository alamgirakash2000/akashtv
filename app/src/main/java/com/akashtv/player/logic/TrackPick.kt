package com.akashtv.player.logic

import com.akashtv.player.TrackChoice
import com.akashtv.player.TrackDefaults

/** One track as the picking rules see it. [label] is the name shown in the panel. */
data class TrackRef(val language: String?, val label: String)

/** Rules for which audio and subtitle tracks to start with. */
object TrackPick {

    /** Audio language to ask the track selector for before the tracks are known. */
    fun preferredAudioLanguage(choice: TrackChoice?, defaults: TrackDefaults): String? {
        choice?.audioLanguage?.let { TrackNames.normalize(it)?.let { n -> return n } }
        if (defaults.preferOriginalAudio) TrackNames.normalize(defaults.originalLanguage)?.let { return it }
        return TrackNames.normalize(defaults.audioLanguage)
    }

    /**
     * Subtitle language to turn on, or null for off. A remembered choice wins. Otherwise subtitles
     * come on only when the audio language is known and is not one the viewer understands.
     */
    fun subtitleLanguage(choice: TrackChoice?, defaults: TrackDefaults, audioLanguage: String?): String? {
        if (choice != null) return if (choice.subtitlesOff) null else TrackNames.normalize(choice.subtitleLanguage)
        val want = TrackNames.normalize(defaults.subtitleLanguage) ?: return null
        val audio = TrackNames.normalize(audioLanguage) ?: TrackNames.normalize(defaults.originalLanguage) ?: return null
        val understood = defaults.subtitlesUnlessAudioIn.mapNotNull { TrackNames.normalize(it) }.toSet()
        return if (audio in understood) null else want
    }

    /**
     * Index of the best track for a language and a remembered label, or -1. An exact label match
     * in the right language wins, then the first track in that language, then a label match alone.
     */
    fun bestMatch(tracks: List<TrackRef>, language: String?, label: String?): Int {
        val lang = TrackNames.normalize(language)
        if (lang != null) {
            val same = tracks.withIndex().filter { TrackNames.normalize(it.value.language) == lang }
            if (same.isNotEmpty()) {
                if (label != null) same.firstOrNull { it.value.label.equals(label, ignoreCase = true) }?.let { return it.index }
                return same.first().index
            }
        }
        if (label != null) {
            val i = tracks.indexOfFirst { it.label.equals(label, ignoreCase = true) }
            if (i >= 0) return i
        }
        return -1
    }
}
