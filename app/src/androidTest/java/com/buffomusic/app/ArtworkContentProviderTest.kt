package com.buffomusic.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.buffomusic.core.media.MediaItemMapper
import com.buffomusic.core.model.MediaContent
import com.buffomusic.core.model.MediaId
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@UnstableApi
@RunWith(AndroidJUnit4::class)
class ArtworkContentProviderTest {

    @Test
    fun opensAlbumAndPlaylistArtworkAtFullResolutionThroughContentResolver() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val image = largePng(640, 640)

        TinyImageServer(image).use { server ->
            val mapper = MediaItemMapper(context)
            val album = MediaContent.Album(
                id = MediaId.of("jellyfin", "album", "42"),
                title = "Test Album",
                artworkUri = "${server.baseUrl}/album?maxWidth=544&maxHeight=544",
            )
            val playlist = MediaContent.Playlist(
                id = MediaId.of("jellyfin", "playlist", "43"),
                title = "Test Playlist",
                artworkUri = "${server.baseUrl}/playlist?maxWidth=544&maxHeight=544",
            )

            val albumUri = mapper.toMediaItem(album).mediaMetadata.artworkUri
            val playlistUri = mapper.toMediaItem(playlist).mediaMetadata.artworkUri

            assertNotNull(albumUri)
            assertNotNull(playlistUri)
            val albumContentUri = albumUri!!
            val playlistContentUri = playlistUri!!
            assertEquals("content", albumContentUri.scheme)
            assertEquals("content", playlistContentUri.scheme)
            assertEquals("album", albumContentUri.pathSegments.first())
            assertEquals("playlist", playlistContentUri.pathSegments.first())
            assertEquals("v3", albumContentUri.pathSegments.last())
            assertEquals("v3", playlistContentUri.pathSegments.last())
            assertEquals("image/jpeg", context.contentResolver.getType(albumContentUri))

            val albumBitmap = context.contentResolver
                .openInputStream(albumContentUri)
                ?.use { BitmapFactory.decodeStream(it) }
            val playlistBitmap = context.contentResolver
                .openInputStream(playlistContentUri)
                ?.use { BitmapFactory.decodeStream(it) }

            assertNotNull(albumBitmap)
            assertNotNull(playlistBitmap)
            val albumImage = albumBitmap!!
            val playlistImage = playlistBitmap!!
            assertTrue("album cover width=${albumImage.width}", albumImage.width >= 500)
            assertTrue("playlist cover width=${playlistImage.width}", playlistImage.width >= 500)
            assertTrue("album cover height=${albumImage.height}", albumImage.height >= 500)
            assertTrue("playlist cover height=${playlistImage.height}", playlistImage.height >= 500)
        }
    }

    private fun largePng(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.rgb(40, 120, 200))
        return ByteArrayOutputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            bitmap.recycle()
            output.toByteArray()
        }
    }

    private class TinyImageServer(private val image: ByteArray) : Closeable {
        private val server = ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        val baseUrl: String = "http://127.0.0.1:${server.localPort}"

        private val worker = Thread({ serve() }, "artwork-test-server").apply {
            isDaemon = true
            start()
        }

        private fun serve() {
            while (!server.isClosed) {
                try {
                    server.accept().use { socket ->
                        socket.soTimeout = 5_000
                        val reader = socket.getInputStream()
                            .bufferedReader(Charsets.ISO_8859_1)
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                        }
                        val headers = "HTTP/1.1 200 OK\r\n" +
                            "Content-Type: image/png\r\n" +
                            "Content-Length: ${image.size}\r\n" +
                            "Connection: close\r\n\r\n"
                        val output = socket.getOutputStream()
                        output.write(headers.toByteArray(Charsets.ISO_8859_1))
                        output.write(image)
                        output.flush()
                    }
                } catch (_: Exception) {
                    if (server.isClosed) return
                }
            }
        }

        override fun close() {
            runCatching { server.close() }
            worker.interrupt()
        }
    }
}
