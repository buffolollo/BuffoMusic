package com.buffomusic.core.media

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log

/**
 * Read-only artwork provider for Android Auto browse items and the player.
 *
 * The URI only identifies `/<kind>/<coverId>/<version>`; the actual remote URL is
 * looked up from [ArtworkStore], so arbitrary file paths or URLs can never be
 * injected through a URI. Access is restricted by calling UID to BuffoMusic, the
 * system, Android Auto and the Google app.
 */
class ArtworkContentProvider : ContentProvider() {

    private lateinit var appContext: Context

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        appContext = ctx.applicationContext
        return true
    }

    override fun getType(uri: Uri): String = "image/jpeg"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? {
        throw UnsupportedOperationException("Artwork provider is read-only")
    }

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int {
        throw UnsupportedOperationException("Artwork provider is read-only")
    }

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int {
        throw UnsupportedOperationException("Artwork provider is read-only")
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") {
            throw SecurityException("Artwork provider only supports read-only access")
        }
        if (!isAllowedCaller(appContext)) {
            throw SecurityException("Artwork provider access denied")
        }

        val request = parseRequest(uri)
        if (request == null) {
            Log.d(TAG, "rejected artwork uri=$uri")
            throw java.io.FileNotFoundException("Invalid artwork URI")
        }

        val packages = callerPackages(appContext)
        Log.d(
            TAG,
            "openFile uid=${Binder.getCallingUid()} callers=$packages uri=$uri " +
                "kind=${request.kind} cover=${request.coverId} mode=$mode",
        )

        val file = ArtworkCache.getInstance(appContext).fileFor(request.kind, request.coverId)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun parseRequest(uri: Uri): ArtworkRequest? {
        if (uri.scheme != "content") return null
        if (uri.authority != ArtworkUris.authority(appContext)) return null
        val segments = uri.pathSegments
        if (segments.size != 3) return null

        val kind = segments[0]
        val coverId = segments[1]
        val version = segments[2]
        if (kind !in ArtworkUris.ALLOWED_KINDS) return null
        if (!ArtworkUris.COVER_ID_PATTERN.matches(coverId)) return null
        if (version != ArtworkUris.VERSION) return null
        return ArtworkRequest(kind, coverId)
    }

    private fun isAllowedCaller(context: Context): Boolean {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid() || uid == Process.SYSTEM_UID) return true
        val packages = runCatching { context.packageManager.getPackagesForUid(uid) }
            .getOrNull()
            ?: return false
        return packages.any { it == context.packageName || it in ALLOWED_PACKAGES }
    }

    private fun callerPackages(context: Context): List<String> {
        val uid = Binder.getCallingUid()
        val packages = runCatching { context.packageManager.getPackagesForUid(uid) }
            .getOrNull()
            ?.toList()
            .orEmpty()
        return packages.ifEmpty { listOf("uid:$uid") }
    }

    private data class ArtworkRequest(val kind: String, val coverId: String)

    private companion object {
        const val TAG = "BuffoArtwork"
        val ALLOWED_PACKAGES = setOf(
            "com.google.android.projection.gearhead",
            "com.google.android.googlequicksearchbox",
        )
    }
}
