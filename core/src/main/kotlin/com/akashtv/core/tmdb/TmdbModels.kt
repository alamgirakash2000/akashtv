package com.akashtv.core.tmdb

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TmdbGenre(val id: Int = 0, val name: String = "")

@Serializable
data class TmdbCast(
    val id: Long = 0,
    val name: String = "",
    val character: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    val order: Int = 99,
    @SerialName("known_for_department") val department: String? = null,
)

@Serializable
data class TmdbCrew(
    val id: Long = 0,
    val name: String = "",
    val job: String? = null,
    val department: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
data class TmdbCredits(val cast: List<TmdbCast> = emptyList(), val crew: List<TmdbCrew> = emptyList())

@Serializable
data class TmdbVideo(
    val key: String = "",
    val site: String = "",
    val type: String = "",
    val name: String = "",
    val official: Boolean = false,
    @SerialName("iso_639_1") val language: String? = null,
    val size: Int = 0,
    @SerialName("published_at") val publishedAt: String? = null,
)

@Serializable
data class TmdbVideos(val results: List<TmdbVideo> = emptyList())

@Serializable
data class TmdbImage(
    @SerialName("file_path") val filePath: String = "",
    @SerialName("iso_639_1") val language: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val width: Int = 0,
    val height: Int = 0,
)

@Serializable
data class TmdbImages(
    val logos: List<TmdbImage> = emptyList(),
    val backdrops: List<TmdbImage> = emptyList(),
    val posters: List<TmdbImage> = emptyList(),
)

@Serializable
data class TmdbExternalIds(@SerialName("imdb_id") val imdbId: String? = null)

@Serializable
data class TmdbListItem(
    val id: Long = 0,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("media_type") val mediaType: String? = null,
    val popularity: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    val overview: String? = null,
    @SerialName("genre_ids") val genreIds: List<Int> = emptyList(),
) {
    val displayTitle: String get() = title ?: name ?: ""
    val original: String get() = originalTitle ?: originalName ?: displayTitle
    val year: Int? get() = (releaseDate ?: firstAirDate)?.take(4)?.toIntOrNull()
}

@Serializable
data class TmdbPage(val results: List<TmdbListItem> = emptyList(), @SerialName("total_results") val total: Int = 0)

@Serializable
data class TmdbKeyword(val id: Long = 0, val name: String = "")

/** Movies put keywords under "keywords", shows under "results". */
@Serializable
data class TmdbKeywords(val keywords: List<TmdbKeyword>? = null, val results: List<TmdbKeyword>? = null) {
    val all: List<TmdbKeyword> get() = keywords ?: results ?: emptyList()
}

@Serializable
data class TmdbAltTitle(val title: String = "", @SerialName("iso_3166_1") val country: String? = null)

/** Movies put alternative titles under "titles", shows under "results". */
@Serializable
data class TmdbAltTitles(val titles: List<TmdbAltTitle>? = null, val results: List<TmdbAltTitle>? = null) {
    val all: List<TmdbAltTitle> get() = titles ?: results ?: emptyList()
}

@Serializable
data class TmdbReleaseDate(val certification: String = "", val type: Int = 0)

@Serializable
data class TmdbReleaseCountry(
    @SerialName("iso_3166_1") val country: String = "",
    @SerialName("release_dates") val dates: List<TmdbReleaseDate> = emptyList(),
)

@Serializable
data class TmdbReleaseDates(val results: List<TmdbReleaseCountry> = emptyList())

@Serializable
data class TmdbContentRating(@SerialName("iso_3166_1") val country: String = "", val rating: String = "")

@Serializable
data class TmdbContentRatings(val results: List<TmdbContentRating> = emptyList())

@Serializable
data class TmdbSeasonSummary(
    @SerialName("season_number") val number: Int = 0,
    @SerialName("episode_count") val episodeCount: Int = 0,
    val name: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val overview: String? = null,
)

@Serializable
data class TmdbSpokenLanguage(
    @SerialName("iso_639_1") val code: String = "",
    @SerialName("english_name") val englishName: String? = null,
)

@Serializable
data class TmdbCreator(val id: Long = 0, val name: String = "")

/** Details of a movie or a show with everything appended in one call. */
@Serializable
data class TmdbDetails(
    val id: Long = 0,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("original_language") val originalLanguage: String? = null,
    val overview: String? = null,
    val tagline: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @SerialName("number_of_seasons") val numberOfSeasons: Int? = null,
    @SerialName("number_of_episodes") val numberOfEpisodes: Int? = null,
    val genres: List<TmdbGenre> = emptyList(),
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("vote_average") val voteAverage: Double = 0.0,
    @SerialName("vote_count") val voteCount: Int = 0,
    val popularity: Double = 0.0,
    @SerialName("spoken_languages") val spokenLanguages: List<TmdbSpokenLanguage> = emptyList(),
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("created_by") val createdBy: List<TmdbCreator> = emptyList(),
    val seasons: List<TmdbSeasonSummary> = emptyList(),
    val credits: TmdbCredits? = null,
    val videos: TmdbVideos? = null,
    val images: TmdbImages? = null,
    @SerialName("external_ids") val externalIds: TmdbExternalIds? = null,
    val recommendations: TmdbPage? = null,
    val similar: TmdbPage? = null,
    val keywords: TmdbKeywords? = null,
    @SerialName("alternative_titles") val alternativeTitles: TmdbAltTitles? = null,
    @SerialName("release_dates") val releaseDates: TmdbReleaseDates? = null,
    @SerialName("content_ratings") val contentRatings: TmdbContentRatings? = null,
) {
    val displayTitle: String get() = title ?: name ?: ""
    val original: String get() = originalTitle ?: originalName ?: displayTitle
    val date: String? get() = releaseDate ?: firstAirDate
    val year: Int? get() = date?.take(4)?.toIntOrNull()
    val runtimeMin: Int? get() = runtime?.takeIf { it > 0 } ?: episodeRunTime.firstOrNull { it > 0 }

    /** Age rating. Prefer the US value, then India, then Bangladesh, then anything. */
    fun certification(): String? {
        val order = listOf("US", "IN", "BD", "GB")
        releaseDates?.results?.let { list ->
            for (c in order) list.firstOrNull { it.country == c }?.dates
                ?.firstOrNull { it.certification.isNotBlank() }?.let { return it.certification }
        }
        contentRatings?.results?.let { list ->
            for (c in order) list.firstOrNull { it.country == c && it.rating.isNotBlank() }?.let { return it.rating }
        }
        return null
    }

    fun directors(): List<String> {
        val d = credits?.crew.orEmpty().filter { it.job == "Director" }.map { it.name }
        return (d.ifEmpty { createdBy.map { it.name } }).distinct()
    }

    /** Best transparent title logo: the title's own language, then English, then any. */
    fun bestLogo(): String? {
        val logos = images?.logos.orEmpty().filter { it.filePath.isNotEmpty() && !it.filePath.endsWith(".svg") }
        if (logos.isEmpty()) return null
        val lang = originalLanguage
        val pick = logos.filter { it.language == "en" }.maxByOrNull { it.voteAverage }
            ?: logos.filter { it.language == lang }.maxByOrNull { it.voteAverage }
            ?: logos.filter { it.language == null }.maxByOrNull { it.voteAverage }
            ?: logos.maxByOrNull { it.voteAverage }
        return pick?.filePath
    }
}

@Serializable
data class TmdbEpisode(
    @SerialName("episode_number") val number: Int = 0,
    @SerialName("season_number") val season: Int = 0,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
    val id: Long = 0,
)

@Serializable
data class TmdbSeason(
    @SerialName("season_number") val number: Int = 0,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    val episodes: List<TmdbEpisode> = emptyList(),
)

object TmdbImagesUrl {
    private const val BASE = "https://image.tmdb.org/t/p/"
    fun poster(path: String?, size: String = "w342") = path?.let { if (it.startsWith("http")) it else BASE + size + it }
    fun backdrop(path: String?, size: String = "w1280") = path?.let { if (it.startsWith("http")) it else BASE + size + it }
    fun logo(path: String?, size: String = "w500") = path?.let { if (it.startsWith("http")) it else BASE + size + it }
    fun profile(path: String?, size: String = "w185") = path?.let { if (it.startsWith("http")) it else BASE + size + it }
    fun still(path: String?, size: String = "w300") = path?.let { if (it.startsWith("http")) it else BASE + size + it }

    /** The TMDB file name inside a provider image URL, for example "/abc.jpg". */
    fun pathOf(url: String?): String? {
        if (url == null || !url.contains("image.tmdb.org")) return null
        val name = url.substringAfterLast('/')
        return if (name.contains('.')) "/$name" else null
    }
}

@Serializable
data class TmdbPerson(
    val id: Long = 0,
    val name: String = "",
    @SerialName("known_for_department") val department: String? = null,
    val popularity: Double = 0.0,
)

@Serializable
data class TmdbPersonPage(val results: List<TmdbPerson> = emptyList())

@Serializable
data class TmdbPersonCredits(val cast: List<TmdbListItem> = emptyList(), val crew: List<TmdbListItem> = emptyList())
