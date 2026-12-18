package com.akashtv.ui.images

import android.content.Context
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.akashtv.AppGraph
import com.akashtv.core.tmdb.TmdbImagesUrl
import okio.Path.Companion.toOkioPath

/** Image loading for the whole app. One loader with a memory cache and a large disk cache. */
object Images {
    private const val DISK_BYTES = 350L * 1024 * 1024

    fun install(context: Context, graph: AppGraph) {
        SingletonImageLoader.setSafe { ctx ->
            ImageLoader.Builder(ctx)
                .components { add(OkHttpNetworkFetcherFactory(callFactory = { graph.session.imageHttp })) }
                .memoryCache { MemoryCache.Builder().maxSizePercent(ctx, 0.18).build() }
                .diskCache {
                    DiskCache.Builder()
                        .directory(context.cacheDir.resolve("img").toOkioPath())
                        .maxSizeBytes(DISK_BYTES)
                        .build()
                }
                .build()
        }
    }

    /** Clears both image caches. Used by Settings. */
    fun clear(context: Context) {
        val loader = SingletonImageLoader.get(context)
        loader.memoryCache?.clear()
        loader.diskCache?.clear()
    }

    /**
     * Sizes picked for a 1080p screen. Provider links that point at TMDB are rewritten to the
     * same sizes, so a poster never downloads the original file.
     */
    fun poster(url: String?): String? = sized(url, "w342") { TmdbImagesUrl.poster(it, "w342") }
    fun posterSmall(url: String?): String? = sized(url, "w185") { TmdbImagesUrl.poster(it, "w185") }
    fun backdrop(url: String?): String? = sized(url, "w1280") { TmdbImagesUrl.backdrop(it, "w1280") }
    fun backdropSmall(url: String?): String? = sized(url, "w780") { TmdbImagesUrl.backdrop(it, "w780") }
    fun logo(url: String?): String? = sized(url, "w500") { TmdbImagesUrl.logo(it, "w500") }
    fun still(url: String?): String? = sized(url, "w300") { TmdbImagesUrl.still(it, "w300") }
    fun profile(url: String?): String? = sized(url, "w185") { TmdbImagesUrl.profile(it, "w185") }

    private inline fun sized(url: String?, size: String, build: (String) -> String?): String? {
        if (url.isNullOrBlank()) return null
        if (!url.startsWith("http")) return build(url)
        if (!url.contains("image.tmdb.org")) return url
        if (url.contains("/$size/")) return url
        val path = TmdbImagesUrl.pathOf(url) ?: return url
        return build(path)
    }
}
