package com.buffomusic.core.media

import android.content.Context
import android.util.Log
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Maps opaque, URL-independent cover ids back to the remote artwork URL.
 *
 * Browse items only carry `content://.../<kind>/<coverId>/<version>`; the provider
 * never accepts a path or URL from the URI itself. The mapping is kept in memory
 * for instant URI creation and appended to a small file off the main thread so a
 * provider call after process death can still resolve the cover.
 */
internal class ArtworkStore private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val urls = ConcurrentHashMap<String, String>()
    private val persistedIds = ConcurrentHashMap.newKeySet<String>()
    private val registryFile = File(appContext.filesDir, "artwork_registry_v2.tsv")
    private val writer = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "buffo-artwork-registry").apply { isDaemon = true }
    }

    @Volatile
    private var loadedFromDisk = false

    fun coverIdFor(remoteUrl: String): String {
        val id = sha256(remoteUrl)
        urls[id] = remoteUrl
        if (persistedIds.add(id)) {
            writer.execute {
                runCatching {
                    registryFile.parentFile?.mkdirs()
                    registryFile.appendText("$id\t$remoteUrl\n")
                }.onFailure {
                    Log.w(TAG, "Could not persist artwork url for $id", it)
                }
            }
        }
        return id
    }

    fun urlFor(coverId: String): String? {
        urls[coverId]?.let { return it }
        ensureLoaded()
        return urls[coverId]
    }

    @Synchronized
    private fun ensureLoaded() {
        if (loadedFromDisk) return
        loadedFromDisk = true
        runCatching {
            if (!registryFile.isFile) return
            registryFile.forEachLine { line ->
                val separator = line.indexOf('\t')
                if (separator <= 0) return@forEachLine
                val id = line.substring(0, separator)
                val url = line.substring(separator + 1)
                if (COVER_ID_PATTERN.matches(id) && url.isNotBlank()) {
                    urls.putIfAbsent(id, url)
                    persistedIds.add(id)
                }
            }
        }.onFailure {
            Log.w(TAG, "Could not read artwork registry", it)
        }
    }

    private fun sha256(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
        return buildString {
            digest.take(16).forEach { byte ->
                val value = byte.toInt() and 0xFF
                if (value < 0x10) append('0')
                append(value.toString(16))
            }
        }
    }

    companion object {
        private const val TAG = "BuffoArtwork"
        private val COVER_ID_PATTERN = Regex("[a-f0-9]{32}")

        @Volatile
        private var instance: ArtworkStore? = null

        fun getInstance(context: Context): ArtworkStore =
            instance ?: synchronized(this) {
                instance ?: ArtworkStore(context.applicationContext).also { instance = it }
            }
    }
}
