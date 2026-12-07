package com.buffomusic.core.media

import android.net.Uri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import com.buffomusic.core.domain.MusicRepository
import com.buffomusic.core.model.MediaId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns our internal `buffomusic://song/<mediaId>` URI into the real stream URL for
 * the owning source. Both sources resolve synchronously: YouTube builds the server
 * URL, Jellyfin builds its authenticated URL. The stream headers are attached to the
 * DataSpec so ExoPlayer sends them on the initial request and on every Range request
 * used for seeking.
 */
@Singleton
@UnstableApi
class QueueResolver @Inject constructor(
    private val repository: MusicRepository,
) : ResolvingDataSource.Resolver {

    override fun resolveDataSpec(dataSpec: DataSpec): DataSpec {
        val uri = dataSpec.uri
        if (uri.scheme != SCHEME) return dataSpec

        // The media id travels percent-encoded inside the path (Uri.encode escapes the
        // "|" separators of "<sourceId>|<type>|<itemId>"), so decode before routing.
        val rawId = Uri.decode(uri.pathSegments.firstOrNull().orEmpty())
        if (rawId.isBlank()) throw IOException("Missing media id in $uri")

        val stream = runBlocking(Dispatchers.IO) {
            repository.resolve(MediaId(rawId))
        }.getOrElse { error ->
            throw IOException(
                error.message ?: "Unable to resolve playback for $rawId",
                error,
            )
        }

        val resolved = dataSpec.buildUpon()
            .setUri(Uri.parse(stream.url))
            .build()
        return if (stream.headers.isEmpty()) {
            resolved
        } else {
            resolved.withAdditionalHeaders(stream.headers)
        }
    }

    private companion object {
        const val SCHEME = "buffomusic"
    }
}
