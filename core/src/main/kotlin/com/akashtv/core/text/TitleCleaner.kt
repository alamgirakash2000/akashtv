package com.akashtv.core.text

/**
 * A provider name split into the title and the tags the provider put around it.
 */
data class CleanTitle(
    val title: String,
    val year: Int? = null,
    /**
     * Audio language written in the name: one ISO 639-1 code, codes joined by "+" ("hi+en"),
     * or "mul" for multi audio with no names. It is not the original language of the film.
     */
    val language: String? = null,
    val dubbed: Boolean = false,
    /** "4K", "FHD", "HD", "SD" or "CAM" when the name says so. */
    val quality: String? = null,
    val season: Int? = null,
    val part: Int? = null,
    /** A second name inside the raw name: bracket text that is not a tag, or the Bengali script name. */
    val alt: String? = null,
)

/**
 * Cleans provider names. This is the same list of steps as tools/catalog/cleaner.py and the
 * patterns are copied one to one, so both give the same result on every name in
 * cleaner_expected.tsv.
 *
 * Tag words are only read where the provider puts tags: inside brackets and after the year.
 * A word like "English" in "English Vinglish (2012)" is part of the title and stays.
 *
 * Every pattern is Unicode aware (see unicodeRegex) so \s, \d and \b mean the same as in Python.
 */
object TitleCleaner {
    private fun rx(p: String) = unicodeRegex(p)

    // Step 1. Text clean up, in this order.
    private val reInvisible = rx("""[﻿​‌‍]""")
    private val reNbsp = rx(""" """)
    private val reLostDash = rx(""" � """)
    private val reLostApos = rx("""(?<=[A-Za-z])�(?=[A-Za-z])""")
    private val reLostOther = rx("""�""")
    private val reDashes = rx("""[‐-―−]""")
    private val reSquotes = rx("""[‘’‚‛´`]""")
    private val reDquotes = rx("""[“”„]""")
    private val reInnerUnderscore = rx("""(?<=[A-Za-z])_(?=[a-z])""")
    private val reUnderscore = rx("""_""")
    private val reDottedName = rx("""^[A-Za-z0-9']+(?:\.[A-Za-z0-9']+){2,}$""")
    private val reDottedWord = rx("""[A-Za-z]{2,}""")
    private val reWordDotWord = rx("""(?<=[A-Za-z]{2})\.(?=[A-Z][A-Za-z])""")
    private val reSpaces = rx("""\s+""")
    private val reSpaceColon = rx("""\s+:""")

    // Step 2. A second name after "|".
    private val rePipe = rx("""\s+\|\s+""")
    private val reBengali = rx("""[ঀ-৿]""")

    // Step 3. Year in brackets.
    private val reBracketYear = rx("""[\(\[]\s*((?:19|20)\d{2})\s*[\)\]]""")

    // Step 4. Other bracket groups.
    private val reBracketGroup = rx("""[\(\[]([^\(\)\[\]]*)[\)\]]""")

    // Tag words, read from the start of the tag text. The first token that fits wins.
    private val tagSep = rx("""^[\s\+\-/&,\.\|\(\)\[\]]+""")
    private val tagWord = rx("""^[^\s\+\-/&,\.\|\(\)\[\]]+""")

    private enum class Kind { MULTI, DUB, LANG, QUALITY, JUNK, SEASON_NOTE, SEASON_RANGE, SEASON, PLATFORM }

    private class Token(val re: Regex, val kind: Kind, val value: String)

    private fun tok(p: String, kind: Kind, value: String = "") =
        Token(rx("""(?i)^(?:$p)(?![A-Za-z0-9])"""), kind, value)

    private val tokens = listOf(
        // dual and multi audio
        tok("""dual\s*\.?\s*audio""", Kind.MULTI),
        tok("""multi\s*\.?\s*(?:audio|language|lang)""", Kind.MULTI),
        tok("""multiaudio""", Kind.MULTI),
        // dubbed
        tok("""dub(?:bed|bing|b)?""", Kind.DUB),
        // two languages glued together
        tok("""hinen|hineng""", Kind.LANG, "hi+en"),
        // languages, long names first
        tok("""bangla|bengali|bangali|bengla""", Kind.LANG, "bn"),
        tok("""hindi""", Kind.LANG, "hi"),
        tok("""english""", Kind.LANG, "en"),
        tok("""tamil""", Kind.LANG, "ta"),
        tok("""telugu""", Kind.LANG, "te"),
        tok("""malayalam""", Kind.LANG, "ml"),
        tok("""kannada""", Kind.LANG, "kn"),
        tok("""marathi""", Kind.LANG, "mr"),
        tok("""punjabi""", Kind.LANG, "pa"),
        tok("""gujarati""", Kind.LANG, "gu"),
        tok("""urdu""", Kind.LANG, "ur"),
        tok("""korean""", Kind.LANG, "ko"),
        tok("""japanese""", Kind.LANG, "ja"),
        tok("""chinese|mandarin""", Kind.LANG, "zh"),
        tok("""turkish""", Kind.LANG, "tr"),
        tok("""spanish""", Kind.LANG, "es"),
        tok("""french""", Kind.LANG, "fr"),
        tok("""arabic""", Kind.LANG, "ar"),
        tok("""thai""", Kind.LANG, "th"),
        tok("""indonesian""", Kind.LANG, "id"),
        // short language codes, only safe inside tags
        tok("""hin|hn|hi""", Kind.LANG, "hi"),
        tok("""eng|en""", Kind.LANG, "en"),
        tok("""ban|bn|bng""", Kind.LANG, "bn"),
        tok("""tam|ta""", Kind.LANG, "ta"),
        tok("""tel|te""", Kind.LANG, "te"),
        tok("""mal|ml""", Kind.LANG, "ml"),
        tok("""kan|kn""", Kind.LANG, "kn"),
        tok("""kor|kr|ko""", Kind.LANG, "ko"),
        tok("""jap|jp""", Kind.LANG, "ja"),
        // quality
        tok("""2160p|4k|uhd""", Kind.QUALITY, "4K"),
        tok("""1080p|fhd|full\s*hd""", Kind.QUALITY, "FHD"),
        tok("""720p|hd""", Kind.QUALITY, "HD"),
        tok("""480p|360p|sd""", Kind.QUALITY, "SD"),
        tok("""dvdscr|hdcam|camrip|hdts|cam|scr""", Kind.QUALITY, "CAM"),
        tok("""hdrip|web\s*-?\s*dl|webrip|web\s*-?\s*rip|bluray|blu\s*-?\s*ray|brrip|bdrip|dvdrip|hdtv|rip""", Kind.JUNK),
        tok("""hevc|x264|x265|h\.?264|h\.?265|10\s*bit|hdr|aac|ac3|dd5\.?1|5\.1""", Kind.JUNK),
        // seasons. "s1-s2" and "s2 added" are notes about the whole show and do not
        // set the season. "(s02)" and "-S2" mark a one season entry.
        tok("""s\s*0*(\d{1,2})\s+(?:added|updated)""", Kind.SEASON_NOTE),
        tok("""s\s*0*(\d{1,2})\s*-\s*s?\s*0*(\d{1,2})""", Kind.SEASON_RANGE),
        tok("""season\s*0*(\d{1,2})\s*-\s*0*(\d{1,2})""", Kind.SEASON_RANGE),
        tok("""s\s*0*(\d{1,2})\s*e\s*0*(\d{1,4})""", Kind.SEASON),
        tok("""s\s*0*(\d{1,2})""", Kind.SEASON),
        tok("""season\s*0*(\d{1,2})""", Kind.SEASON),
        tok("""e\s*0*(\d{1,4})""", Kind.JUNK),
        // words the provider adds that are not part of the title
        tok("""full\s*movie|full|complete|updated|added|new|to""", Kind.JUNK),
        tok("""web\s*series|series|shorts|natok|telefilm|teleflim|teleflims|eid""", Kind.JUNK),
        tok("""bongo|binge|chorki|hoichoi|zee5|iscreen|netflix|nf|hotstar|sonyliv|amazon|prime|jiocinema|addatimes|klikk|toffee""", Kind.PLATFORM),
        tok("""reloaded|extended|uncut|unrated|remastered|directors\s*cut|official|org|original|hq""", Kind.JUNK),
        tok("""18\+|\+18|a""", Kind.JUNK),
    )

    // Step 6. Tags that are safe to find inside the title part too.
    private const val LANG_WORDS = "bangla|bengali|hindi|english|tamil|telugu|malayalam|kannada|marathi|punjabi|urdu|korean"
    private val reHeadLangDub = rx("""(?i)\s+($LANG_WORDS)\s*-?\s*dub(?:bed|bing)?\b.*$""")
    private val reHeadDub = rx("""(?i)\s+dub(?:bed|bing)?\s*$""")
    private val reHeadMulti = rx("""(?i)\s+(?:dual|multi)\s*\.?\s*audio\b""")
    private val reHeadQuality = rx("""(?i)\s+(2160p|1080p|720p|480p|4k|uhd|fhd|hdrip|web-?dl|webrip|bluray|dvdscr|hdcam|hevc|x264|x265)(?![A-Za-z0-9])""")
    private val reHeadAdult = rx("""\s+18\+(?=\s|$)""")
    private val reHeadFullMovie = rx("""(?i)\s+full\s+movie\b""")
    private val reHeadTrailPlatform = rx("""(?i)(?<=\S)\s+(nf|netflix|hoichoi|chorki|binge|bongo|zee5|iscreen|hotstar|sonyliv|full|complete)$""")

    // Step 7. Season markers in the title part. "Yakamoz S-245" is a real title and stays.
    private val reHeadSxxEyy = rx("""(?i)(?:^|[\s\-.])S(\d{1,2})\s?E(\d{1,4})(?![A-Za-z0-9]).*$""")
    private val reHeadSeason = rx("""(?i)(?:^|[\s\-.])(?:S|Season\s?)0*(\d{1,2})(?![A-Za-z0-9\-]).*$""")

    // Step 8. A bare year at the end when no bracket year was found. "Blade Runner 2099" stays.
    private val reBareYear = rx("""(?<=\S)[\s\-]+((?:19[3-9]|20[0-3])\d)$""")
    private const val BARE_YEAR_MAX = 2030

    // Step 9. Tidy the ends.
    private val reEmptyBrackets = rx("""[\(\[]\s*[\)\]]""")
    private val reTrimEnds = rx("""^[\s\-:|,/]+|[\s\-:|,/]+$""")

    // Step 10. Part number. The title keeps the words, only the number is read.
    private val rePart = rx("""(?i)\b(?:part|chapter|vol\.?|volume)\s*[:.\-]?\s*(\d{1,2}|i{1,3}|iv|v|vi{0,3}|ix|x|one|two|three|four|five|six)(?![A-Za-z0-9])""")
    private val partWords = mapOf(
        "i" to 1, "ii" to 2, "iii" to 3, "iv" to 4, "v" to 5, "vi" to 6, "vii" to 7, "viii" to 8, "ix" to 9, "x" to 10,
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6,
    )

    private val qualityRank = mapOf("" to 0, "CAM" to 1, "SD" to 2, "HD" to 3, "FHD" to 4, "4K" to 5)

    /** What the tag readers found so far. */
    private class Tags {
        var dubbed = false
        var quality = ""
        var season: Int? = null
        var alt = ""
        val langs = ArrayList<String>()
        var dubLang = ""
        var multi = false
    }

    /** Step 1 alone: encoding repairs, quotes, dashes, underscores, dots and spaces. */
    fun normalize(raw: String): String {
        var s = reInvisible.replace(raw, "")
        s = reNbsp.replace(s, " ")
        s = reLostDash.replace(s, " - ")
        s = reLostApos.replace(s, "'")
        s = reLostOther.replace(s, "")
        s = reDashes.replace(s, "-")
        s = reSquotes.replace(s, "'")
        s = reDquotes.replace(s, "\"")
        s = reInnerUnderscore.replace(s, "")
        s = reUnderscore.replace(s, " ")
        s = reSpaces.replace(s, " ").trim()
        if (reDottedName.containsMatchIn(s) && reDottedWord.containsMatchIn(s)) s = s.replace('.', ' ')
        s = reWordDotWord.replace(s, " ")
        s = reSpaceColon.replace(s, ":")
        return s
    }

    /** Reads tag tokens from text into out. True when every word was a known tag. */
    private fun parseTags(text: String, out: Tags): Boolean {
        var rest = text
        var allKnown = true
        var prevKind: Kind? = null
        while (true) {
            rest = tagSep.replace(rest, "")
            if (rest.isEmpty()) break
            var hit: Token? = null
            var m: MatchResult? = null
            for (t in tokens) {
                m = t.re.find(rest)
                if (m != null) {
                    hit = t
                    break
                }
            }
            if (hit == null || m == null) {
                // Unknown word: skip it.
                allKnown = false
                val w = tagWord.find(rest)
                rest = if (w != null) rest.substring(w.range.last + 1) else rest.substring(1)
                prevKind = null
                continue
            }
            when (hit.kind) {
                Kind.LANG -> hit.value.split('+').forEach { if (it !in out.langs) out.langs += it }
                Kind.DUB -> {
                    out.dubbed = true
                    if (prevKind == Kind.LANG && out.langs.isNotEmpty()) out.dubLang = out.langs.last()
                }
                Kind.MULTI -> out.multi = true
                Kind.QUALITY -> if (qualityRank.getValue(hit.value) > qualityRank.getValue(out.quality)) out.quality = hit.value
                Kind.SEASON -> if (out.season == null) out.season = m.groupValues[1].toInt()
                else -> {}
            }
            prevKind = hit.kind
            rest = rest.substring(m.range.last + 1)
        }
        return allKnown
    }

    fun clean(raw: String): CleanTitle {
        val out = Tags()
        var year: String? = null

        // Step 1
        var s = normalize(raw)

        // Step 2
        val parts = rePipe.split(s)
        if (parts.size > 1) {
            var keep = parts.filter { !reBengali.containsMatchIn(it) }
            var other = parts.filter { reBengali.containsMatchIn(it) }
            if (keep.isEmpty()) {
                keep = listOf(parts[0])
                other = parts.drop(1)
            } else if (other.isEmpty()) {
                other = keep.drop(1)
                keep = listOf(keep[0])
            }
            s = keep[0]
            out.alt = other.joinToString(" ")
            // A year that sat after the second name still counts.
            if (!reBracketYear.containsMatchIn(s)) {
                reBracketYear.find(out.alt)?.let { m ->
                    s = s + " (" + m.groupValues[1] + ")"
                    out.alt = reSpaces.replace(reBracketYear.replace(out.alt, ""), " ").trim()
                }
            }
        }

        // Step 3
        var head: String
        var tail: String
        val ym = reBracketYear.find(s)
        if (ym != null) {
            year = ym.groupValues[1]
            head = s.substring(0, ym.range.first)
            tail = reBracketYear.replace(s.substring(ym.range.last + 1), " ")
        } else {
            head = s
            tail = ""
        }

        // Step 4
        while (true) {
            val g = reBracketGroup.find(head) ?: break
            val inner = g.groupValues[1].trim()
            val start = g.range.first
            val end = g.range.last + 1
            head = if (inner.isNotEmpty() && parseTags(inner, Tags())) {
                parseTags(inner, out)
                head.substring(0, start) + " " + head.substring(end)
            } else if (start == 0) {
                inner + head.substring(end)
            } else {
                if (inner.isNotEmpty() && out.alt.isEmpty()) out.alt = inner
                head.substring(0, start) + " " + head.substring(end)
            }
            head = reSpaces.replace(head, " ").trim()
        }

        // Step 5
        if (tail.isNotBlank()) parseTags(tail, out)

        // Step 6
        reHeadLangDub.find(head)?.let { m ->
            parseTags(head.substring(m.range.first), out)
            head = head.substring(0, m.range.first)
        }
        if (reHeadDub.containsMatchIn(head)) {
            out.dubbed = true
            head = reHeadDub.replace(head, "")
        }
        if (reHeadMulti.containsMatchIn(head)) {
            out.multi = true
            head = reHeadMulti.replace(head, " ")
        }
        for (q in reHeadQuality.findAll(head).map { it.groupValues[1] }.toList()) parseTags(q, out)
        head = reHeadQuality.replace(head, " ")
        head = reHeadAdult.replace(head, " ")
        head = reHeadFullMovie.replace(head, " ")
        head = reSpaces.replace(head, " ").trim()
        head = reHeadTrailPlatform.replace(head, "")

        // Step 7
        val sm = reHeadSxxEyy.find(head) ?: reHeadSeason.find(head)
        if (sm != null && sm.range.first > 0) {
            if (out.season == null) out.season = sm.groupValues[1].toInt()
            head = head.substring(0, sm.range.first)
            head = reHeadTrailPlatform.replace(reTrimEnds.replace(head, ""), "")
        }

        // Step 8
        if (year == null) {
            head = reTrimEnds.replace(head, "")
            reBareYear.find(head)?.let { m ->
                if (m.groupValues[1].toInt() <= BARE_YEAR_MAX) {
                    year = m.groupValues[1]
                    head = head.substring(0, m.range.first)
                }
            }
        }

        // Step 9
        head = reEmptyBrackets.replace(head, " ")
        head = reSpaces.replace(head, " ")
        head = reTrimEnds.replace(head, "")
        val title = head.ifEmpty { normalize(raw) }

        // Step 10
        val part = rePart.find(title)?.groupValues?.get(1)?.lowercase()?.let { v ->
            if (v.all { it.isDigit() }) v.toInt() else partWords[v]
        }

        // The language next to "dubbed" wins, then every language named, then multi audio.
        val lang = when {
            out.dubLang.isNotEmpty() -> out.dubLang
            out.langs.isNotEmpty() -> out.langs.joinToString("+")
            out.multi -> "mul"
            else -> null
        }
        return CleanTitle(
            title = title,
            year = year?.toInt(),
            language = lang,
            dubbed = out.dubbed,
            quality = out.quality.ifEmpty { null },
            season = out.season,
            part = part,
            alt = out.alt.ifEmpty { null },
        )
    }
}
