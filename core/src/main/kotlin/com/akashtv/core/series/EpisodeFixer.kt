package com.akashtv.core.series

import com.akashtv.core.text.Text
import com.akashtv.core.text.TitleCleaner

/** One provider episode after cleanup and lining up with TMDB. */
data class FixedEpisode(
    val id: Long,
    val season: Int,
    val episode: Int,
    val title: String,
    val plot: String?,
    val still: String?,
    val runtimeMin: Int?,
    val airDate: String?,
    /** True when the title, plot or still came from TMDB. */
    val filledFromTmdb: Boolean,
    /** True when the provider numbering was wrong and got corrected. */
    val renumbered: Boolean,
)

data class ProviderEpisode(
    val id: Long,
    val season: Int,
    val episodeNum: Int,
    val rawTitle: String,
    val plot: String?,
    val still: String?,
    val durationSecs: Int?,
    val releaseDate: String?,
    /** Position in the provider list, used when nothing else orders the episodes. */
    val order: Int,
)

data class TmdbEpisodeInfo(
    val season: Int,
    val episode: Int,
    val title: String?,
    val plot: String?,
    val stillPath: String?,
    val runtimeMin: Int?,
    val airDate: String?,
)

object EpisodeFixer {
    private val sxe = Regex("(?i)\\bS(\\d{1,2})\\s*[ .-]?\\s*E(\\d{1,3})\\b")
    private val xForm = Regex("\\b(\\d{1,2})x(\\d{1,3})\\b")
    private val epWord = Regex("(?i)^(episode|ep\\.?|part|chapter|parbo|porbo|episod)\\s*(\\d{1,3})$")
    private val seasonInName = Regex("(?i)\\s*[(\\[-]?\\s*(?:season|s|sezon|shizn)\\s*(\\d{1,2})\\s*[)\\]]?\\s*$")

    /** Season and episode numbers written inside a title, like "S01E05" or "1x05". */
    fun numbersIn(title: String): Pair<Int, Int>? {
        sxe.find(title)?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        xForm.find(title)?.let { return it.groupValues[1].toInt() to it.groupValues[2].toInt() }
        return null
    }

    // "Show - S01E03 - Title" or "Show - S01E03". The same pattern as parse_episode in
    // tools/catalog/cleaner.py, so both agree on episode_expected.tsv.
    private val episodeLine = com.akashtv.core.text.unicodeRegex("(?i)^(.*?)[\\s\\-]*\\bS(\\d{1,3})\\s?E(\\d{1,4})\\b(?:\\s*-\\s*(.*))?$")
    private val placeholder = com.akashtv.core.text.unicodeRegex("(?i)^(?:episode|ep\\.?)\\s*\\d+$")
    private val nameSplit = Regex("\\s+[-|:]\\s+")

    /**
     * Turns "Gangs of London - S01E03 - Episode 3" into null (a placeholder) and
     * "Class of '07 - S01E01 - Bird Shit" into "Bird Shit". The text after "SxxEyy - " is
     * kept as it is, so real titles like "Chapter 1" or "1893" stay.
     * A name with no episode number that is only the show name, maybe with a season or
     * "Full" note ("Kota Factory - S02 Full"), has no episode title.
     */
    fun cleanTitle(raw: String, seriesName: String): String? {
        val t = TitleCleaner.normalize(raw)
        episodeLine.find(t)?.let { m ->
            val title = m.groups[4]?.value?.trim().orEmpty()
            return if (title.isEmpty() || placeholder.matches(title)) null else title
        }
        val show = Text.norm(TitleCleaner.clean(seriesName).title)
        val own = Text.norm(TitleCleaner.clean(t).title)
        if (own.isEmpty() || own == show || own == Text.norm(seriesName)) return null
        // Drop a leading series name if present.
        val parts = t.split(nameSplit, limit = 2)
        val rest = if (parts.size == 2 && Text.norm(parts[0]) == show) parts[1].trim() else t
        if (rest.isBlank() || placeholder.matches(rest)) return null
        if (Text.norm(rest) == show) return null
        return rest
    }

    /** "Show Season 2" to ("Show", 2). Names without a season marker give null. */
    fun seasonInSeriesName(name: String): Pair<String, Int>? {
        val m = seasonInName.find(name) ?: return null
        val base = name.substring(0, m.range.first).trim().trimEnd('-', ':', ' ')
        if (base.length < 2) return null
        return base to m.groupValues[1].toInt()
    }

    /**
     * Fix order and fill gaps. Numbers written in the title win over the provider numbers,
     * then TMDB fills missing titles, plots, stills and runtimes for the same season and episode.
     */
    fun fix(seriesName: String, provider: List<ProviderEpisode>, tmdb: List<TmdbEpisodeInfo>): List<FixedEpisode> {
        val byKey = tmdb.associateBy { it.season to it.episode }
        // Episodes with no usable number get numbers by their list order inside the season.
        val numbered = provider.map { p ->
            val inTitle = numbersIn(p.rawTitle)
            val season = inTitle?.first ?: p.season.takeIf { it > 0 } ?: 1
            val ep = inTitle?.second ?: p.episodeNum.takeIf { it > 0 } ?: 0
            Triple(p, season, ep)
        }
        val fixedNumbers = numbered.groupBy { it.second }.flatMap { (season, list) ->
            val dupes = list.groupBy { it.third }.any { it.key == 0 || it.value.size > 1 }
            if (!dupes) list.map { Triple(it.first, season, it.third) }
            else list.sortedBy { it.first.order }.mapIndexed { i, t -> Triple(t.first, season, i + 1) }
        }
        return fixedNumbers.map { (p, season, ep) ->
            val t = byKey[season to ep]
            val providerTitle = cleanTitle(p.rawTitle, seriesName)
            val title = providerTitle ?: t?.title?.takeIf { it.isNotBlank() && !epWord.matches(it) } ?: "Episode $ep"
            val plot = p.plot?.takeIf { it.isNotBlank() } ?: t?.plot?.takeIf { it.isNotBlank() }
            val still = p.still?.takeIf { it.isNotBlank() } ?: t?.stillPath
            val filled = (providerTitle == null && t?.title != null) ||
                (p.plot.isNullOrBlank() && !t?.plot.isNullOrBlank()) ||
                (p.still.isNullOrBlank() && t?.stillPath != null)
            FixedEpisode(
                id = p.id,
                season = season,
                episode = ep,
                title = title,
                plot = plot,
                still = still,
                runtimeMin = p.durationSecs?.let { (it + 30) / 60 }?.takeIf { it > 0 } ?: t?.runtimeMin,
                airDate = p.releaseDate ?: t?.airDate,
                filledFromTmdb = filled,
                renumbered = season != p.season || ep != p.episodeNum,
            )
        }.sortedWith(compareBy({ it.season }, { it.episode }))
    }
}
