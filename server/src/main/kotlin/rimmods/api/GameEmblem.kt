package rimmods.api

import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.Duration
import kotlin.io.path.createDirectories
import kotlin.io.path.isRegularFile

/**
 * The RimWorld emblem for the Apply button. Not shipped with the app: downloaded once from the
 * RimWorld wiki into [cacheFile] and served from there. When it cannot be had, the client draws
 * its own silhouette instead.
 *
 * A failed download is not retried until restart: the app works offline, and the wiki should
 * not get a request on every page load.
 */
class GameEmblem(private val cacheFile: Path, private val fetch: () -> ByteArray? = ::download) {
    private var failed = false

    /** The cached emblem, downloading it first if needed; null when it is unavailable. */
    @Synchronized
    fun file(): Path? {
        if (cacheFile.isRegularFile()) return cacheFile
        if (failed) return null
        val bytes = runCatching(fetch).getOrNull()?.takeIf(::isPng)
        if (bytes == null) {
            failed = true
            return null
        }
        cacheFile.parent.createDirectories()
        val tmp = Files.createTempFile(cacheFile.parent, "emblem", ".tmp")
        Files.write(tmp, bytes)
        Files.move(tmp, cacheFile, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        return cacheFile
    }

    companion object {
        const val URL = "https://rimworldwiki.com/images/rw-logo2.png"
        const val MAX_BYTES = 1 shl 20
        private val PNG_SIGNATURE = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)

        private fun isPng(b: ByteArray) =
            b.size in PNG_SIGNATURE.size..MAX_BYTES && b.copyOf(PNG_SIGNATURE.size).contentEquals(PNG_SIGNATURE)

        private fun download(): ByteArray? {
            val client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL)
                .build()
            val request = HttpRequest.newBuilder(URI(URL)).timeout(Duration.ofSeconds(10)).build()
            val response = client.send(request, HttpResponse.BodyHandlers.ofByteArray())
            return response.body().takeIf { response.statusCode() == 200 }
        }
    }
}
