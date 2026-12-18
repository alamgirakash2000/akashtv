package com.akashtv.core.xtream

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.DecodeSequenceMode
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeToSequence
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.io.InputStream
import kotlin.coroutines.coroutineContext

data class XtreamCredentials(val server: String, val username: String, val password: String) {
    /** Never print the password. */
    override fun toString(): String = "XtreamCredentials(server=<hidden>, username=<hidden>)"

    companion object {
        /** Accepts "host:port", "http://host:port/", or a full player_api.php link. */
        fun normalizeServer(raw: String): String {
            var s = raw.trim()
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "http://$s"
            s = s.substringBefore("/player_api.php").substringBefore("/get.php").trimEnd('/')
            return s
        }
    }
}

/** An error that never carries the request URL, so credentials cannot leak into logs. */
class XtreamException(message: String, cause: Throwable? = null) : IOException(message, cause)

class XtreamClient(credentials: XtreamCredentials, private val http: OkHttpClient) {
    private val server = XtreamCredentials.normalizeServer(credentials.server)
    private val user = credentials.username
    private val pass = credentials.password
    private val base: HttpUrl = server.toHttpUrlOrNull() ?: throw XtreamException("Server address is not valid")

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private fun api(action: String?, vararg params: Pair<String, Any>): HttpUrl =
        base.newBuilder()
            .addPathSegment("player_api.php")
            .addQueryParameter("username", user)
            .addQueryParameter("password", pass)
            .apply {
                if (action != null) addQueryParameter("action", action)
                params.forEach { (k, v) -> addQueryParameter(k, v.toString()) }
            }
            .build()

    private suspend fun <T> open(url: HttpUrl, what: String, block: suspend (InputStream) -> T): T =
        withContext(Dispatchers.IO) {
            val call = http.newCall(Request.Builder().url(url).header("Accept", "application/json").build())
            val response = try {
                call.execute()
            } catch (e: IOException) {
                throw XtreamException("$what failed: ${e.javaClass.simpleName}")
            }
            response.use {
                if (!it.isSuccessful) throw XtreamException("$what failed with HTTP ${it.code}")
                block(it.body.byteStream())
            }
        }

    private suspend fun obj(action: String?, vararg params: Pair<String, Any>): JsonObject =
        open(api(action, *params), action ?: "login") { stream ->
            when (val e = json.decodeFromStream(stream)) {
                is JsonObject -> e
                else -> JsonObject(emptyMap())
            }
        }

    private fun Json.decodeFromStream(stream: InputStream): JsonElement =
        decodeFromString(JsonElement.serializer(), stream.bufferedReader().readText())

    /** Streams a JSON array one object at a time. Large catalogs never sit in memory whole. */
    private suspend fun streamArray(action: String, onItem: (JsonObject) -> Unit): Int =
        open(api(action), action) { stream ->
            var count = 0
            val ctx = coroutineContext
            val seq = json.decodeToSequence(stream, JsonElement.serializer(), DecodeSequenceMode.ARRAY_WRAPPED)
            for (e in seq) {
                if (count % 500 == 0) ctx.ensureActive()
                if (e is JsonObject) {
                    onItem(e)
                    count++
                }
            }
            count
        }

    suspend fun account(): XAccount = XAccount.from(obj(null))

    suspend fun liveCategories(): List<XCategory> = categories("get_live_categories")
    suspend fun vodCategories(): List<XCategory> = categories("get_vod_categories")
    suspend fun seriesCategories(): List<XCategory> = categories("get_series_categories")

    private suspend fun categories(action: String): List<XCategory> {
        val out = ArrayList<XCategory>()
        streamArray(action) { o -> XCategory.from(o)?.let(out::add) }
        return out
    }

    suspend fun forEachLive(onItem: (XLive) -> Unit): Int =
        streamArray("get_live_streams") { o -> XLive.from(o)?.let(onItem) }

    suspend fun forEachVod(onItem: (XVod) -> Unit): Int =
        streamArray("get_vod_streams") { o -> XVod.from(o)?.let(onItem) }

    suspend fun forEachSeries(onItem: (XSeries) -> Unit): Int =
        streamArray("get_series") { o -> XSeries.from(o)?.let(onItem) }

    suspend fun vodInfo(streamId: Long): XVodInfo? =
        XVodInfo.from(obj("get_vod_info", "vod_id" to streamId))

    suspend fun seriesInfo(seriesId: Long): XSeriesInfo =
        XSeriesInfo.from(obj("get_series_info", "series_id" to seriesId))

    /** Opens the full XMLTV guide as a stream. */
    suspend fun <T> xmltv(block: suspend (InputStream) -> T): T {
        val url = base.newBuilder()
            .addPathSegment("xmltv.php")
            .addQueryParameter("username", user)
            .addQueryParameter("password", pass)
            .build()
        return open(url, "xmltv", block)
    }

    fun liveUrl(streamId: Long, ext: String = "ts"): String = "$server/live/$user/$pass/$streamId.$ext"
    fun movieUrl(streamId: Long, ext: String): String = "$server/movie/$user/$pass/$streamId.$ext"
    fun episodeUrl(episodeId: Long, ext: String): String = "$server/series/$user/$pass/$episodeId.$ext"
}
