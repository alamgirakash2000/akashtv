package com.akashtv.core.tmdb

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Spaces requests out so we stay well under the TMDB limit of about 40 per second. */
class RateLimiter(perSecond: Int) {
    private val gapMs = 1000L / perSecond
    private val mutex = Mutex()
    private var next = 0L

    suspend fun acquire() {
        val wait = mutex.withLock {
            val now = System.currentTimeMillis()
            val at = maxOf(now, next)
            next = at + gapMs
            at - now
        }
        if (wait > 0) delay(wait)
    }

    suspend fun pause(ms: Long) {
        mutex.withLock { next = maxOf(next, System.currentTimeMillis() + ms) }
    }
}

class TmdbClient(
    apiKey: String,
    private val http: OkHttpClient,
    private val limiter: RateLimiter = RateLimiter(20),
    /** Optional raw JSON cache keyed by request path and query. */
    private val cache: TmdbCache? = null,
) {
    private val key = apiKey.trim()
    private val bearer = key.startsWith("eyJ")
    val enabled: Boolean = key.isNotEmpty()

    private val base = "https://api.themoviedb.org/3/".toHttpUrl()
    val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; explicitNulls = false; isLenient = true }

    var requestCount = 0
        private set

    private fun url(path: String, params: Map<String, String?>): HttpUrl {
        val b = base.newBuilder().addPathSegments(path.trimStart('/'))
        if (!bearer) b.addQueryParameter("api_key", key)
        params.forEach { (k, v) -> if (v != null) b.addQueryParameter(k, v) }
        return b.build()
    }

    private fun cacheKey(path: String, params: Map<String, String?>) =
        path + "?" + params.entries.filter { it.value != null }.sortedBy { it.key }.joinToString("&") { "${it.key}=${it.value}" }

    /** Returns the raw body, or null for 404. Throws IOException on network trouble. */
    suspend fun getRaw(path: String, params: Map<String, String?> = emptyMap(), maxAgeMs: Long = Long.MAX_VALUE): String? {
        if (!enabled) return null
        val ck = cacheKey(path, params)
        // The cache is a database on the phone side, so it never runs on the calling thread.
        cache?.let { c -> withContext(Dispatchers.IO) { c.get(ck, maxAgeMs) } }?.let { return it }
        var attempt = 0
        while (true) {
            limiter.acquire()
            val req = Request.Builder().url(url(path, params)).apply {
                if (bearer) header("Authorization", "Bearer $key")
                header("Accept", "application/json")
            }.build()
            val result = withContext(Dispatchers.IO) {
                try {
                    http.newCall(req).execute().use { r ->
                        requestCount++
                        when {
                            r.isSuccessful -> Result.Body(r.body.string())
                            r.code == 404 -> Result.NotFound
                            r.code == 429 -> Result.Retry((r.header("Retry-After")?.toLongOrNull() ?: 2) * 1000)
                            r.code >= 500 -> Result.Retry(1500)
                            else -> Result.Fail("TMDB $path HTTP ${r.code}")
                        }
                    }
                } catch (e: IOException) {
                    Result.Retry(1000, e)
                }
            }
            when (result) {
                is Result.Body -> {
                    cache?.let { c -> withContext(Dispatchers.IO) { c.put(ck, result.text) } }
                    return result.text
                }
                Result.NotFound -> return null
                is Result.Fail -> throw IOException(result.message)
                is Result.Retry -> {
                    if (++attempt > 4) throw IOException("TMDB $path failed after retries", result.cause)
                    limiter.pause(result.waitMs)
                    delay(result.waitMs)
                }
            }
        }
    }

    private sealed interface Result {
        data class Body(val text: String) : Result
        data object NotFound : Result
        data class Fail(val message: String) : Result
        data class Retry(val waitMs: Long, val cause: Throwable? = null) : Result
    }

    private suspend fun <T> get(serializer: KSerializer<T>, path: String, params: Map<String, String?> = emptyMap(), maxAgeMs: Long = Long.MAX_VALUE): T? {
        val raw = getRaw(path, params, maxAgeMs) ?: return null
        return json.decodeFromString(serializer, raw)
    }

    private val imageLangs = com.akashtv.core.match.Matcher.IMAGE_LANGS

    suspend fun movie(id: Long): TmdbDetails? = get(
        TmdbDetails.serializer(), "movie/$id",
        mapOf(
            "append_to_response" to "credits,videos,images,external_ids,recommendations,similar,keywords,alternative_titles,release_dates",
            "include_image_language" to imageLangs,
            "include_video_language" to "en,bn,hi,ta,te,ml,ko,ja,es,fr,null",
        ),
    )

    suspend fun tv(id: Long): TmdbDetails? = get(
        TmdbDetails.serializer(), "tv/$id",
        mapOf(
            "append_to_response" to "credits,videos,images,external_ids,recommendations,similar,keywords,alternative_titles,content_ratings",
            "include_image_language" to imageLangs,
            "include_video_language" to "en,bn,hi,ta,te,ml,ko,ja,es,fr,null",
        ),
    )

    suspend fun season(tvId: Long, season: Int): TmdbSeason? =
        get(TmdbSeason.serializer(), "tv/$tvId/season/$season")

    /** language asks TMDB for titles in that language, for example "bn". */
    suspend fun searchMovie(query: String, year: Int? = null, language: String? = null): List<TmdbListItem> =
        get(TmdbPage.serializer(), "search/movie", mapOf("query" to query, "year" to year?.toString(), "include_adult" to "false", "language" to language))
            ?.results.orEmpty()

    suspend fun searchTv(query: String, year: Int? = null, language: String? = null): List<TmdbListItem> =
        get(TmdbPage.serializer(), "search/tv", mapOf("query" to query, "first_air_date_year" to year?.toString(), "include_adult" to "false", "language" to language))
            ?.results.orEmpty()

    suspend fun searchPerson(query: String): List<TmdbPerson> =
        get(TmdbPersonPage.serializer(), "search/person", mapOf("query" to query, "include_adult" to "false"))
            ?.results.orEmpty()

    /** Everything a person was in, as cast or crew. */
    suspend fun personCredits(personId: Long, tv: Boolean): TmdbPersonCredits? =
        get(TmdbPersonCredits.serializer(), "person/$personId/" + if (tv) "tv_credits" else "movie_credits")

    /** Weekly trending. Cached for 12 hours. */
    suspend fun trendingWeek(page: Int = 1): List<TmdbListItem> =
        get(TmdbPage.serializer(), "trending/all/week", mapOf("page" to page.toString()), maxAgeMs = 12 * 3600_000L)
            ?.results.orEmpty()
}

interface TmdbCache {
    fun get(key: String, maxAgeMs: Long): String?
    fun put(key: String, body: String)
}
