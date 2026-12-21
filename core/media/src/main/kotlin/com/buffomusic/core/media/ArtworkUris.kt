package com.buffomusic.core.media

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import com.buffomusic.core.model.MediaId
import com.buffomusic.core.model.upgradeArtworkUri

/**
 * Builds the stable `content://` URIs Android Auto receives as browse artwork.
 * URI creation is entirely in-memory; downloading and decoding happen only in
 * [ArtworkContentProvider.openFile].
 */
object ArtworkUris {

    /** Bumping this invalidates Android Auto's own cached copy of every cover. */
    const val VERSION = "v3"
    const val AUTHORITY_SUFFIX = ".artwork"

    val ALLOWED_KINDS = setOf("album", "artist", "playlist", "genre", "song", "section")
    val COVER_ID_PATTERN = Regex("[a-f0-9]{32}")

    fun authority(context: Context): String = context.packageName + AUTHORITY_SUFFIX

    fun contentUri(
        context: Context,
        kind: String,
        coverId: String,
        version: String = VERSION,
    ): Uri = Uri.Builder()
        .scheme(ContentResolver.SCHEME_CONTENT)
        .authority(authority(context))
        .appendPath(kind)
        .appendPath(coverId)
        .appendPath(version)
        .build()

    /**
     * Converts a remote artwork URL into our versioned content URI. Non-HTTP
     * artwork (for example a bundled `android.resource://` tile) is kept as-is.
     */
    fun forRemoteArtwork(
        context: Context,
        contentId: MediaId,
        artworkUri: String?,
        fallbackResId: Int,
    ): String {
        val upgraded = upgradeArtworkUri(artworkUri)?.takeIf { it.isNotBlank() }
        val remote = upgraded?.takeIf {
            it.startsWith("http://", ignoreCase = true) ||
                it.startsWith("https://", ignoreCase = true)
        }
        if (remote != null) {
            val kind = contentId.type.lowercase().takeIf { it in ALLOWED_KINDS } ?: "section"
            val coverId = ArtworkStore.getInstance(context).coverIdFor(remote)
            return contentUri(context, kind, coverId).toString()
        }
        return upgraded ?: resourceUri(context, fallbackResId).toString()
    }

    fun resourceUri(context: Context, resId: Int): Uri {
        val resources = context.resources
        return Uri.Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(resources.getResourcePackageName(resId))
            .appendPath(resources.getResourceTypeName(resId))
            .appendPath(resources.getResourceEntryName(resId))
            .build()
    }
}
