package com.buffomusic.app

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import dagger.hilt.android.HiltAndroidApp
import java.util.Locale
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

@HiltAndroidApp
class BuffoMusicApp : Application(), SingletonImageLoader.Factory {

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = {
                            OkHttpClient.Builder()
                                .addInterceptor(YouTubeThumbnailFallbackInterceptor())
                                .build()
                        },
                    ),
                )
            }
            .build()
}

/**
 * Prefers YouTube's 1280x720 maxres thumbnail. Not every video has one (older
 * uploads return 404), so retry with the next-best standard thumbnail instead of
 * leaving a blank tile. This also upgrades hqdefault URLs persisted by older app
 * versions before they hit the image cache.
 */
private class YouTubeThumbnailFallbackInterceptor : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val url = request.url
        val segments = url.pathSegments
        if (url.host !in YOUTUBE_HOSTS ||
            segments.size != 3 ||
            !segments[0].equals("vi", ignoreCase = true) ||
            !isThumbnailFile(segments[2])
        ) {
            return chain.proceed(request)
        }

        val videoId = segments[1]
        val requestedFile = segments[2].lowercase(Locale.ROOT)
        val candidates = when (requestedFile) {
            HQ_DEFAULT, MAXRES_DEFAULT, SD_DEFAULT ->
                listOf(MAXRES_DEFAULT, SD_DEFAULT, HQ_DEFAULT)
            else -> listOf(requestedFile, HQ_DEFAULT)
        }

        var lastResponse: Response? = null
        for (file in candidates) {
            lastResponse?.close()
            val candidateUrl = url.newBuilder()
                .encodedPath("/vi/$videoId/$file")
                .build()
            val response = chain.proceed(request.newBuilder().url(candidateUrl).build())
            if (response.code != 404) return response
            lastResponse = response
        }
        return lastResponse ?: chain.proceed(request)
    }

    private fun isThumbnailFile(file: String): Boolean =
        THUMBNAIL_FILES.any { it.equals(file, ignoreCase = true) }

    private companion object {
        val YOUTUBE_HOSTS = setOf("i.ytimg.com", "img.youtube.com")
        const val MAXRES_DEFAULT = "maxresdefault.jpg"
        const val SD_DEFAULT = "sddefault.jpg"
        const val HQ_DEFAULT = "hqdefault.jpg"
        val THUMBNAIL_FILES = setOf(
            "default.jpg",
            "mqdefault.jpg",
            "hqdefault.jpg",
            "sddefault.jpg",
            "maxresdefault.jpg",
        )
    }
}
