package com.akashtv.trailer

import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/** HTTP for trailers: the NewPipe page fetches and the video bytes share one OkHttp client. */
internal object TrailerHttp {

    /** Same desktop browser string NewPipe itself uses for page fetches. */
    const val BROWSER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .addInterceptor(VideoHeaders)
            .build()
    }

    /**
     * YouTube video servers check that the request looks like it comes from the same app that asked
     * for the stream. The client name is in the "c" parameter of the url, so the headers follow it.
     */
    private object VideoHeaders : Interceptor {
        override fun intercept(chain: Interceptor.Chain): okhttp3.Response {
            val request = chain.request()
            val url = request.url.toString()
            if (!request.url.host.endsWith("googlevideo.com")) return chain.proceed(request)
            val builder = request.newBuilder()
            // Without a Range header the video server sends the file at about 0.6 Mbps. With one it
            // sends at full speed. The player leaves the header out when it reads from the start.
            if (request.header("Range") == null) builder.header("Range", "bytes=0-")
            when {
                YoutubeParsingHelper.isVisionOsStreamingUrl(url) ->
                    builder.header("User-Agent", YoutubeParsingHelper.getVisionOsUserAgent(NewPipe.getPreferredLocalization()))
                YoutubeParsingHelper.isWebStreamingUrl(url) -> builder
                    .header("User-Agent", BROWSER_AGENT)
                    .header("Origin", "https://www.youtube.com")
                    .header("Referer", "https://www.youtube.com/")
                else -> builder.header("User-Agent", BROWSER_AGENT)
            }
            return chain.proceed(builder.build())
        }
    }

    /** The downloader NewPipe needs for its page and API requests. */
    class NewPipeDownloader(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val method = request.httpMethod()
            val data = request.dataToSend()
            val body = when {
                data != null -> data.toRequestBody()
                method == "POST" || method == "PUT" -> ByteArray(0).toRequestBody()
                else -> null
            }
            val builder = okhttp3.Request.Builder()
                .url(request.url())
                .method(method, body)
                .header("User-Agent", BROWSER_AGENT)
            request.headers().forEach { (name, values) ->
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            client.newCall(builder.build()).execute().use { r ->
                if (r.code == 429) throw ReCaptchaException("YouTube asked for a captcha", request.url())
                val text = r.body.string()
                return Response(r.code, r.message, r.headers.toMultimap(), text, r.request.url.toString())
            }
        }
    }
}
