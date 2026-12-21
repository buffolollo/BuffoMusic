package com.buffomusic.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.buffomusic.core.model.ARTWORK_TARGET_SIZE
import com.buffomusic.core.model.artworkRequestCandidates
import java.io.File
import java.io.FileNotFoundException
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * Disk cache and downloader for Android Auto artwork.
 *
 * Every cover is scaled to fit a [ARTWORK_TARGET_SIZE] square and stored as JPEG
 * so Android Auto gets a predictable, sharp image regardless of the source
 * format or size. The cache key includes the cover id, pixel size and version;
 * old tiny/unsized files are deleted on first use.
 */
internal class ArtworkCache private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val cacheRoot = File(appContext.cacheDir, CACHE_DIR)
    private val currentDir = File(cacheRoot, ArtworkUris.VERSION)
    private val fileLocks = ConcurrentHashMap<String, Any>()
    private val cleanupDone = AtomicBoolean(false)
    private val placeholderLock = Any()

    private val client = OkHttpClient.Builder()
        .connectTimeout(15L, TimeUnit.SECONDS)
        .readTimeout(30L, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    fun fileFor(kind: String, coverId: String): File {
        cleanupIfNeeded()

        val fileName = cacheFileName(coverId)
        val cacheFile = File(currentDir, fileName)
        if (cacheFile.isFile && cacheFile.length() > 0) {
            logPixels("disk cache hit", cacheFile)
            return cacheFile
        }

        val lock = fileLocks.computeIfAbsent(fileName) { Any() }
        synchronized(lock) {
            if (cacheFile.isFile && cacheFile.length() > 0) {
                logPixels("disk cache hit", cacheFile)
                return cacheFile
            }

            val remoteUrl = ArtworkStore.getInstance(appContext).urlFor(coverId)
            if (remoteUrl.isNullOrBlank()) {
                Log.d(TAG, "no registered cover kind=$kind id=$coverId")
                return placeholderFile()
            }

            val candidates = artworkRequestCandidates(remoteUrl, ARTWORK_TARGET_SIZE)
            Log.d(
                TAG,
                "cover kind=$kind id=$coverId source=${redactUrl(remoteUrl)} " +
                    "candidates=${candidates.joinToString(",") { redactUrl(it) }}",
            )
            if (downloadCover(candidates, cacheFile)) {
                logPixels("cached", cacheFile)
                return cacheFile
            }

            Log.d(TAG, "cover unavailable kind=$kind id=$coverId; serving placeholder")
            return placeholderFile()
        }
    }

    private fun cacheFileName(coverId: String): String =
        "${coverId}_w${ARTWORK_TARGET_SIZE}_v${ArtworkUris.VERSION}.jpg"

    private fun downloadCover(candidates: List<String>, destination: File): Boolean {
        val parent = destination.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val raw = File(parent, "${destination.name}.download")

        for (candidate in candidates) {
            raw.delete()
            val request = Request.Builder()
                .url(candidate)
                .header("User-Agent", "BuffoMusic/1.0 (Android)")
                .build()
            try {
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    if (!response.isSuccessful) {
                        Log.d(TAG, "download url=${redactUrl(candidate)} http=$code")
                        return@use
                    }
                    response.body.byteStream().use { input ->
                        raw.outputStream().use { output -> input.copyTo(output) }
                    }
                    val bytes = raw.length()
                    val bounds = decodeBounds(raw)
                    Log.d(
                        TAG,
                        "download url=${redactUrl(candidate)} http=$code bytes=$bytes " +
                            "sourcePixels=${bounds?.first ?: 0}x${bounds?.second ?: 0}",
                    )
                    val cached = writeScaledJpeg(raw, destination)
                    if (cached != null) {
                        Log.d(
                            TAG,
                            "cached jpeg file=${destination.name} bytes=${destination.length()} " +
                                "pixels=${cached.first}x${cached.second}",
                        )
                        return true
                    }
                }
            } catch (error: Exception) {
                Log.d(TAG, "download url=${redactUrl(candidate)} failed=${error.message}")
            } finally {
                raw.delete()
            }
        }
        return false
    }

    /** Decodes [source], fits it inside a 512 square without upscaling, and writes JPEG. */
    private fun writeScaledJpeg(source: File, destination: File): Pair<Int, Int>? {
        val bounds = decodeBounds(source) ?: return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.first, bounds.second, ARTWORK_TARGET_SIZE)
        }
        val decoded = BitmapFactory.decodeFile(source.absolutePath, options) ?: return null

        var scaled = decoded
        if (decoded.width > ARTWORK_TARGET_SIZE || decoded.height > ARTWORK_TARGET_SIZE) {
            val ratio = ARTWORK_TARGET_SIZE.toFloat() / maxOf(decoded.width, decoded.height)
            val width = maxOf(1, (decoded.width * ratio).roundToInt())
            val height = maxOf(1, (decoded.height * ratio).roundToInt())
            scaled = Bitmap.createScaledBitmap(decoded, width, height, true)
            if (scaled !== decoded) decoded.recycle()
        }

        val width = scaled.width
        val height = scaled.height
        val temp = File(destination.parentFile, "${destination.name}.tmp")
        temp.delete()
        val written = try {
            FileOutputStream(temp).use { output ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, output)
            }
        } catch (error: Exception) {
            Log.w(TAG, "could not encode cover jpeg", error)
            false
        } finally {
            scaled.recycle()
        }
        if (!written || temp.length() <= 0) {
            temp.delete()
            return null
        }
        if (destination.exists()) destination.delete()
        if (!temp.renameTo(destination)) {
            temp.copyTo(destination, overwrite = true)
            temp.delete()
        }
        return if (destination.isFile && destination.length() > 0) {
            width to height
        } else {
            null
        }
    }

    private fun sampleSize(width: Int, height: Int, target: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= target && height / (sample * 2) >= target) {
            sample *= 2
        }
        return sample
    }

    private fun decodeBounds(file: File): Pair<Int, Int>? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, options)
        return if (options.outWidth > 0 && options.outHeight > 0) {
            options.outWidth to options.outHeight
        } else {
            null
        }
    }

    private fun logPixels(label: String, file: File) {
        val bounds = decodeBounds(file) ?: return
        Log.d(
            TAG,
            "$label file=${file.name} bytes=${file.length()} " +
                "pixels=${bounds.first}x${bounds.second}",
        )
    }

    private fun placeholderFile(): File = synchronized(placeholderLock) {
        val file = File(cacheRoot, PLACEHOLDER_NAME)
        if (file.isFile && file.length() > 0) return file

        val parent = file.parentFile ?: throw FileNotFoundException("No cache directory")
        if (!parent.exists() && !parent.mkdirs()) {
            throw FileNotFoundException("Cannot create artwork cache directory")
        }
        val temp = File(parent, "$PLACEHOLDER_NAME.tmp")
        temp.delete()
        val bitmap = BitmapFactory.decodeResource(
            appContext.resources,
            R.drawable.section_music_tile,
        ) ?: throw FileNotFoundException("Cannot decode artwork placeholder")
        try {
            val written = FileOutputStream(temp).use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)
            }
            if (!written || temp.length() <= 0) {
                temp.delete()
                throw FileNotFoundException("Empty artwork placeholder")
            }
        } finally {
            bitmap.recycle()
        }
        if (file.exists()) file.delete()
        if (!temp.renameTo(file)) {
            temp.copyTo(file, overwrite = true)
            temp.delete()
        }
        file
    }

    private fun cleanupIfNeeded() {
        if (!cleanupDone.compareAndSet(false, true)) return
        try {
            val allowed = Regex(
                "^[a-f0-9]{32}_w${ARTWORK_TARGET_SIZE}_v${ArtworkUris.VERSION}\\.jpg$",
            )
            appContext.cacheDir.listFiles()
                .orEmpty()
                .filter { it.name.startsWith(CACHE_DIR) }
                .forEach { entry ->
                    if (entry.name != CACHE_DIR) {
                        // Remove an older cache directory layout.
                        entry.deleteRecursively()
                        return@forEach
                    }
                    entry.listFiles().orEmpty().forEach { child ->
                        when {
                            child.isDirectory && child.name != ArtworkUris.VERSION ->
                                child.deleteRecursively()

                            child.isDirectory -> child.listFiles().orEmpty().forEach { cached ->
                                if (!cached.isFile || !allowed.matches(cached.name)) {
                                    cached.delete()
                                }
                            }

                            child.name == PLACEHOLDER_NAME -> Unit
                            // Old small/unsized files directly in the artwork directory.
                            else -> child.delete()
                        }
                    }
                }
        } catch (error: Exception) {
            Log.w(TAG, "artwork cache cleanup failed", error)
        }
    }

    private fun redactUrl(url: String): String =
        url.replace(Regex("([?&]api_key=)[^&]+", RegexOption.IGNORE_CASE), "$1***")

    companion object {
        private const val TAG = "BuffoArtwork"
        private const val CACHE_DIR = "artwork"
        private const val PLACEHOLDER_NAME = "placeholder.jpg"

        @Volatile
        private var instance: ArtworkCache? = null

        fun getInstance(context: Context): ArtworkCache =
            instance ?: synchronized(this) {
                instance ?: ArtworkCache(context.applicationContext).also { instance = it }
            }
    }
}
