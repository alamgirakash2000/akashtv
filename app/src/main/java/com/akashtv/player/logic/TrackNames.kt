package com.akashtv.player.logic

import java.util.Locale

/** Turns raw track data into names people read: "Bangla", "English 5.1", "Hindi [Original]". */
object TrackNames {

    private val names = mapOf(
        "bn" to "Bangla", "en" to "English", "hi" to "Hindi", "ur" to "Urdu", "ar" to "Arabic",
        "ta" to "Tamil", "te" to "Telugu", "ml" to "Malayalam", "kn" to "Kannada", "mr" to "Marathi",
        "pa" to "Punjabi", "gu" to "Gujarati", "or" to "Odia", "as" to "Assamese", "ne" to "Nepali",
        "si" to "Sinhala", "es" to "Spanish", "fr" to "French", "de" to "German", "it" to "Italian",
        "pt" to "Portuguese", "ru" to "Russian", "ja" to "Japanese", "ko" to "Korean", "zh" to "Chinese",
        "tr" to "Turkish", "fa" to "Persian", "id" to "Indonesian", "ms" to "Malay", "th" to "Thai",
        "vi" to "Vietnamese", "nl" to "Dutch", "pl" to "Polish", "sv" to "Swedish", "no" to "Norwegian",
        "nb" to "Norwegian", "da" to "Danish", "fi" to "Finnish", "el" to "Greek", "he" to "Hebrew",
        "uk" to "Ukrainian", "cs" to "Czech", "hu" to "Hungarian", "ro" to "Romanian", "tl" to "Filipino",
    )

    private val threeToTwo = mapOf(
        "ben" to "bn", "eng" to "en", "hin" to "hi", "urd" to "ur", "ara" to "ar", "tam" to "ta",
        "tel" to "te", "mal" to "ml", "kan" to "kn", "mar" to "mr", "pan" to "pa", "guj" to "gu",
        "ori" to "or", "asm" to "as", "nep" to "ne", "sin" to "si", "spa" to "es", "fre" to "fr",
        "fra" to "fr", "ger" to "de", "deu" to "de", "ita" to "it", "por" to "pt", "rus" to "ru",
        "jpn" to "ja", "kor" to "ko", "chi" to "zh", "zho" to "zh", "tur" to "tr", "per" to "fa",
        "fas" to "fa", "ind" to "id", "may" to "ms", "msa" to "ms", "tha" to "th", "vie" to "vi",
        "dut" to "nl", "nld" to "nl", "pol" to "pl", "swe" to "sv", "nor" to "no", "nob" to "nb",
        "dan" to "da", "fin" to "fi", "gre" to "el", "ell" to "el", "heb" to "he", "ukr" to "uk",
        "cze" to "cs", "ces" to "cs", "hun" to "hu", "rum" to "ro", "ron" to "ro", "fil" to "tl", "tgl" to "tl",
    )

    /** Some files write the language as a word instead of a code. */
    private val words = mapOf(
        "bangla" to "bn", "bengali" to "bn", "english" to "en", "hindi" to "hi", "urdu" to "ur",
        "arabic" to "ar", "tamil" to "ta", "telugu" to "te", "spanish" to "es", "french" to "fr",
        "german" to "de", "italian" to "it", "korean" to "ko", "japanese" to "ja", "chinese" to "zh",
    )

    private val unknown = setOf("und", "mul", "zxx", "mis", "unknown", "")

    private val regionNames = mapOf(
        "pt-br" to "Portuguese (Brazil)", "pt-pt" to "Portuguese (Portugal)", "es-419" to "Spanish (Latin America)",
        "es-es" to "Spanish (Spain)", "es-mx" to "Spanish (Mexico)", "fr-ca" to "French (Canada)",
        "zh-hans" to "Chinese (Simplified)", "zh-cn" to "Chinese (Simplified)", "zh-hant" to "Chinese (Traditional)",
        "zh-tw" to "Chinese (Traditional)", "zh-hk" to "Chinese (Hong Kong)",
    )

    /** Base language as a two letter code when possible. "ben" and "bn-BD" become "bn". Unknown becomes null. */
    fun normalize(code: String?): String? {
        val raw = code?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-') ?: return null
        if (raw in unknown) return null
        words[raw]?.let { return it }
        val base = raw.substringBefore('-')
        if (base in unknown) return null
        return threeToTwo[base] ?: base
    }

    /** Written out language name, or null when the code means nothing. */
    fun languageName(code: String?): String? {
        val raw = code?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-') ?: return null
        val base = normalize(raw) ?: return null
        val regional = if (raw.contains('-')) regionNames["$base-${raw.substringAfter('-')}"] else null
        if (regional != null) return regional
        names[base]?.let { return it }
        val shown = Locale.forLanguageTag(base).getDisplayLanguage(Locale.ENGLISH)
        return if (shown.isNullOrBlank() || shown.equals(base, ignoreCase = true)) null else shown
    }

    /** "5.1" for 6 channels, "7.1" for 8. Stereo and mono need no tag. */
    fun channelTag(channels: Int): String? = when (channels) {
        6 -> "5.1"
        8 -> "7.1"
        else -> null
    }

    fun channelLayout(channels: Int): String = when (channels) {
        1 -> "Mono"
        2 -> "Stereo"
        6 -> "5.1"
        8 -> "7.1"
        else -> if (channels > 0) "$channels ch" else "?"
    }

    fun audioCodecName(mime: String?): String? = when (mime) {
        null -> null
        "audio/mp4a-latm" -> "AAC"
        "audio/ac3" -> "Dolby Digital"
        "audio/eac3" -> "Dolby Digital Plus"
        "audio/eac3-joc" -> "Dolby Atmos"
        "audio/ac4" -> "Dolby AC-4"
        "audio/true-hd" -> "Dolby TrueHD"
        "audio/vnd.dts" -> "DTS"
        "audio/vnd.dts.hd" -> "DTS-HD"
        "audio/vnd.dts.hd;profile=lbr" -> "DTS Express"
        "audio/vnd.dts.uhd;profile=p2" -> "DTS:X"
        "audio/mpeg" -> "MP3"
        "audio/mpeg-L2" -> "MP2"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/flac" -> "FLAC"
        "audio/raw" -> "PCM"
        "audio/alac" -> "ALAC"
        else -> mime.substringAfter('/').uppercase(Locale.ROOT)
    }

    fun videoCodecName(mime: String?): String? = when (mime) {
        null -> null
        "video/avc" -> "H.264"
        "video/hevc" -> "HEVC"
        "video/av01" -> "AV1"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/mpeg2" -> "MPEG-2"
        "video/mp4v-es" -> "MPEG-4"
        "video/dolby-vision" -> "Dolby Vision"
        "video/mjpeg" -> "MJPEG"
        else -> mime.substringAfter('/').uppercase(Locale.ROOT)
    }

    /** Raw facts about one audio track, free of Media3 types so the naming is easy to test. */
    data class AudioFacts(
        val language: String?,
        val label: String?,
        val channels: Int,
        val mime: String?,
    )

    data class TextFacts(
        val language: String?,
        val label: String?,
        val forced: Boolean,
        val closedCaptions: Boolean,
    )

    /**
     * Names for a list of audio tracks. Same names get the codec, then the file label, then a
     * number, so every row in the panel can be told apart. [originalLanguage] adds "[Original]"
     * when the title has more than one language.
     */
    fun audioLabels(tracks: List<AudioFacts>, originalLanguage: String? = null): List<String> {
        val langs = tracks.mapNotNull { normalize(it.language) }.toSet()
        val original = normalize(originalLanguage)
        val base = tracks.mapIndexed { i, t ->
            val lang = languageName(t.language) ?: cleanLabel(t.label) ?: "Audio ${i + 1}"
            val ch = channelTag(t.channels)
            val commentary = t.label?.contains("commentary", ignoreCase = true) == true
            buildString {
                append(lang)
                if (ch != null) append(' ').append(ch)
                if (commentary && !lang.contains("commentary", ignoreCase = true)) append(" Commentary")
                if (original != null && langs.size > 1 && normalize(t.language) == original && !commentary) append(" [Original]")
            }
        }
        return dedupe(base, tracks.map { audioCodecName(it.mime) }, tracks.map { cleanLabel(it.label) })
    }

    fun subtitleLabels(tracks: List<TextFacts>): List<String> {
        val base = tracks.mapIndexed { i, t ->
            val lang = languageName(t.language) ?: cleanLabel(t.label) ?: "Subtitles ${i + 1}"
            buildString {
                append(lang)
                if (t.forced) append(" (Forced)")
                if (t.closedCaptions) append(" [CC]")
            }
        }
        return dedupe(base, tracks.map { null }, tracks.map { cleanLabel(it.label) })
    }

    private fun cleanLabel(label: String?): String? = label?.trim()?.takeIf { it.isNotEmpty() }

    /** "India (SDH)" becomes "India, SDH" so it can sit inside one pair of brackets. */
    private fun flat(extra: String): String =
        extra.replace(Regex("\\s*[(\\[]\\s*"), ", ").replace(Regex("\\s*[)\\]]\\s*"), " ").trim().trim(',').trim()

    /** Adds extra detail only where names clash. */
    internal fun dedupe(names: List<String>, first: List<String?>, second: List<String?>): List<String> {
        var out = names.toMutableList()
        for (extra in listOf(first, second)) {
            val counts = out.groupingBy { it }.eachCount()
            out = out.mapIndexed { i, n ->
                val e = extra.getOrNull(i)
                if ((counts[n] ?: 0) > 1 && e != null && !n.contains(e, ignoreCase = true)) "$n (${flat(e)})" else n
            }.toMutableList()
        }
        val seen = HashMap<String, Int>()
        val counts = out.groupingBy { it }.eachCount()
        return out.map { n ->
            if ((counts[n] ?: 0) > 1) {
                val k = (seen[n] ?: 0) + 1
                seen[n] = k
                "$n $k"
            } else n
        }
    }
}
