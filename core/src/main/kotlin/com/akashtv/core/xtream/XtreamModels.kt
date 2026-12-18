package com.akashtv.core.xtream

import com.akashtv.core.json.arr
import com.akashtv.core.json.asObject
import com.akashtv.core.json.double
import com.akashtv.core.json.int
import com.akashtv.core.json.long
import com.akashtv.core.json.obj
import com.akashtv.core.json.str
import com.akashtv.core.json.strings
import com.akashtv.core.text.Text
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

data class XCategory(val id: String, val name: String, val parentId: String?) {
    companion object {
        fun from(o: JsonObject): XCategory? {
            val id = o.str("category_id") ?: return null
            return XCategory(id, Text.tidy(o.str("category_name") ?: id), o.str("parent_id"))
        }
    }
}

data class XLive(
    val streamId: Long,
    val num: Int,
    val name: String,
    val icon: String?,
    val epgChannelId: String?,
    val added: Long,
    val categoryId: String?,
    val tvArchive: Boolean,
) {
    companion object {
        fun from(o: JsonObject): XLive? {
            val id = o.long("stream_id") ?: return null
            return XLive(
                streamId = id,
                num = o.int("num") ?: 0,
                name = Text.tidy(o.str("name") ?: "Channel $id"),
                icon = o.str("stream_icon"),
                epgChannelId = o.str("epg_channel_id"),
                added = o.long("added") ?: 0,
                categoryId = o.str("category_id"),
                tvArchive = (o.int("tv_archive") ?: 0) > 0,
            )
        }
    }
}

data class XVod(
    val streamId: Long,
    val num: Int,
    val name: String,
    val title: String?,
    val year: Int?,
    val icon: String?,
    val rating: Double?,
    val added: Long,
    val plot: String?,
    val cast: String?,
    val director: String?,
    val genre: String?,
    val releaseDate: String?,
    val trailer: String?,
    val runtimeMin: Int?,
    val categoryId: String?,
    val container: String,
    val tmdbId: Long?,
) {
    companion object {
        fun from(o: JsonObject): XVod? {
            val id = o.long("stream_id") ?: return null
            return XVod(
                streamId = id,
                num = o.int("num") ?: 0,
                name = Text.tidy(o.str("name") ?: "Movie $id"),
                title = o.str("title")?.let(Text::tidy),
                year = o.int("year")?.takeIf { it in 1900..2100 },
                icon = o.str("stream_icon"),
                rating = o.double("rating"),
                added = o.long("added") ?: 0,
                plot = o.str("plot")?.let(Text::tidy),
                cast = o.str("cast")?.let(Text::tidy),
                director = o.str("director")?.let(Text::tidy),
                genre = o.str("genre")?.let(Text::tidy),
                releaseDate = o.str("release_date") ?: o.str("releasedate"),
                trailer = o.str("youtube_trailer"),
                runtimeMin = o.int("episode_run_time")?.takeIf { it > 0 },
                categoryId = o.str("category_id"),
                container = o.str("container_extension") ?: "mp4",
                tmdbId = (o.long("tmdb") ?: o.long("tmdb_id"))?.takeIf { it > 0 },
            )
        }
    }
}

data class XSeries(
    val seriesId: Long,
    val num: Int,
    val name: String,
    val title: String?,
    val year: Int?,
    val cover: String?,
    val plot: String?,
    val cast: String?,
    val director: String?,
    val genre: String?,
    val releaseDate: String?,
    val lastModified: Long,
    val rating: Double?,
    val backdrops: List<String>,
    val trailer: String?,
    val runtimeMin: Int?,
    val categoryId: String?,
    val tmdbId: Long?,
) {
    companion object {
        fun from(o: JsonObject): XSeries? {
            val id = o.long("series_id") ?: return null
            return XSeries(
                seriesId = id,
                num = o.int("num") ?: 0,
                name = Text.tidy(o.str("name") ?: "Series $id"),
                title = o.str("title")?.let(Text::tidy),
                year = o.int("year")?.takeIf { it in 1900..2100 },
                cover = o.str("cover"),
                plot = o.str("plot")?.let(Text::tidy),
                cast = o.str("cast")?.let(Text::tidy),
                director = o.str("director")?.let(Text::tidy),
                genre = o.str("genre")?.let(Text::tidy),
                releaseDate = o.str("release_date") ?: o.str("releaseDate"),
                lastModified = o.long("last_modified") ?: 0,
                rating = o.double("rating"),
                backdrops = o.strings("backdrop_path"),
                trailer = o.str("youtube_trailer"),
                runtimeMin = o.int("episode_run_time")?.takeIf { it > 0 },
                categoryId = o.str("category_id"),
                tmdbId = (o.long("tmdb") ?: o.long("tmdb_id"))?.takeIf { it > 0 },
            )
        }
    }
}

data class XSubtitle(val index: Int, val language: String?, val title: String?)

data class XVodInfo(
    val tmdbId: Long?,
    val name: String?,
    val originalName: String?,
    val cover: String?,
    val backdrops: List<String>,
    val durationSecs: Int?,
    val bitrateKbps: Int?,
    val trailer: String?,
    val director: String?,
    val cast: String?,
    val plot: String?,
    val genre: String?,
    val country: String?,
    val releaseDate: String?,
    val rating: Double?,
    val ageRating: String?,
    val subtitles: List<XSubtitle>,
    val audioLanguages: List<String>,
) {
    companion object {
        fun from(root: JsonObject): XVodInfo? {
            val info = root.obj("info") ?: return null
            val audio = info.obj("audio")
            return XVodInfo(
                tmdbId = (info.long("tmdb_id") ?: info.long("tmdb"))?.takeIf { it > 0 },
                name = info.str("name")?.let(Text::tidy),
                originalName = info.str("o_name")?.let(Text::tidy),
                cover = info.str("cover_big") ?: info.str("movie_image"),
                backdrops = info.strings("backdrop_path"),
                durationSecs = info.int("duration_secs")?.takeIf { it > 0 },
                bitrateKbps = info.int("bitrate")?.takeIf { it > 0 },
                trailer = info.str("youtube_trailer"),
                director = info.str("director")?.let(Text::tidy),
                cast = (info.str("cast") ?: info.str("actors"))?.let(Text::tidy),
                plot = (info.str("plot") ?: info.str("description"))?.let(Text::tidy),
                genre = info.str("genre"),
                country = info.str("country"),
                releaseDate = info.str("releasedate") ?: info.str("release_date"),
                rating = info.double("rating"),
                ageRating = info.str("mpaa_rating") ?: info.str("age"),
                subtitles = parseSubs(info.arr("subtitles")),
                audioLanguages = listOfNotNull(audio?.obj("tags")?.str("language")),
            )
        }

        internal fun parseSubs(a: JsonArray?): List<XSubtitle> =
            a?.mapIndexedNotNull { i, e ->
                val o = e.asObject() ?: return@mapIndexedNotNull null
                XSubtitle(o.int("index") ?: i, o.str("language"), o.str("title"))
            } ?: emptyList()
    }
}

data class XSeason(
    val number: Int,
    val name: String?,
    val overview: String?,
    val airDate: String?,
    val cover: String?,
    val episodeCount: Int?,
)

data class XEpisode(
    val id: Long,
    val season: Int,
    val episodeNum: Int,
    val title: String,
    val container: String,
    val tmdbId: Long?,
    val plot: String?,
    val still: String?,
    val durationSecs: Int?,
    val releaseDate: String?,
    val rating: Double?,
    val added: Long,
    val subtitles: List<XSubtitle>,
)

data class XSeriesInfo(
    val name: String?,
    val cover: String?,
    val plot: String?,
    val backdrops: List<String>,
    val seasons: List<XSeason>,
    val episodes: List<XEpisode>,
) {
    companion object {
        fun from(root: JsonObject): XSeriesInfo {
            val info = root.obj("info")
            val seasons = root.arr("seasons")?.mapNotNull { e ->
                val o = e.asObject() ?: return@mapNotNull null
                XSeason(
                    number = o.int("season_number") ?: return@mapNotNull null,
                    name = o.str("name"),
                    overview = o.str("overview"),
                    airDate = o.str("air_date"),
                    cover = o.str("cover_big") ?: o.str("cover"),
                    episodeCount = o.int("episode_count"),
                )
            } ?: emptyList()
            val episodes = ArrayList<XEpisode>()
            // "episodes" is a map of season number to a list, or sometimes a plain list of lists.
            val raw = root["episodes"]
            val groups: List<Pair<String?, JsonArray>> = when (raw) {
                is JsonObject -> raw.entries.mapNotNull { (k, v) -> (v as? JsonArray)?.let { k to it } }
                is JsonArray -> raw.mapNotNull { (it as? JsonArray)?.let { a -> null to a } }
                else -> emptyList()
            }
            for ((key, list) in groups) {
                for (e in list) {
                    val o = e.asObject() ?: continue
                    val inf = o.obj("info")
                    val id = o.long("id") ?: continue
                    episodes += XEpisode(
                        id = id,
                        season = o.int("season") ?: inf?.int("season") ?: key?.toIntOrNull() ?: 1,
                        episodeNum = o.int("episode_num") ?: 0,
                        title = Text.tidy(o.str("title") ?: ""),
                        container = o.str("container_extension") ?: "mp4",
                        tmdbId = inf?.long("tmdb_id")?.takeIf { it > 0 },
                        plot = inf?.str("plot")?.let(Text::tidy),
                        still = inf?.str("movie_image") ?: inf?.str("cover_big"),
                        durationSecs = inf?.int("duration_secs")?.takeIf { it > 0 },
                        releaseDate = inf?.str("release_date") ?: inf?.str("releasedate"),
                        rating = inf?.double("rating"),
                        added = o.long("added") ?: 0,
                        subtitles = XVodInfo.parseSubs(o.arr("subtitles")),
                    )
                }
            }
            return XSeriesInfo(
                name = info?.str("name"),
                cover = info?.str("cover"),
                plot = info?.str("plot"),
                backdrops = info?.strings("backdrop_path") ?: emptyList(),
                seasons = seasons,
                episodes = episodes,
            )
        }
    }
}

data class XAccount(
    val active: Boolean,
    val status: String?,
    val expiresAt: Long?,
    val maxConnections: Int?,
    val activeConnections: Int?,
    val outputFormats: List<String>,
    val serverTimezone: String?,
    val message: String?,
) {
    companion object {
        fun from(root: JsonObject): XAccount {
            val u = root.obj("user_info")
            val s = root.obj("server_info")
            return XAccount(
                active = (u?.int("auth") ?: 0) == 1 && (u?.str("status")?.equals("Active", true) ?: false),
                status = u?.str("status"),
                expiresAt = u?.long("exp_date"),
                maxConnections = u?.int("max_connections"),
                activeConnections = u?.int("active_cons"),
                outputFormats = u?.strings("allowed_output_formats") ?: emptyList(),
                serverTimezone = s?.str("timezone"),
                message = u?.str("message"),
            )
        }
    }
}
