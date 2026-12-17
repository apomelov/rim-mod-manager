package rimmods.api

import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.exists
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class GameEmblemTest {
    private val png = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10, 1, 2, 3)
    private val cache: Path = createTempDirectory("emblem").resolve("cache/rimworld-emblem.png")

    private fun emblem(fetch: () -> ByteArray?): Pair<GameEmblem, () -> Int> {
        var calls = 0
        return GameEmblem(cache) { calls++; fetch() } to { calls }
    }

    @Test
    fun `a cached file is served without downloading`() {
        cache.parent.toFile().mkdirs()
        cache.writeBytes(png)
        val (e, calls) = emblem { error("must not download") }
        assertEquals(cache, e.file())
        assertEquals(0, calls())
    }

    @Test
    fun `the first request downloads into the cache, later ones use it`() {
        val (e, calls) = emblem { png }
        assertEquals(cache, e.file())
        assertContentEquals(png, cache.readBytes())
        assertEquals(cache, e.file())
        assertEquals(1, calls())
    }

    @Test
    fun `a failed download is not retried until restart, and nothing is cached`() {
        val (e, calls) = emblem { null }
        assertNull(e.file())
        assertNull(e.file())
        assertEquals(1, calls())
        assertFalse(cache.exists())
    }

    @Test
    fun `a download that throws counts as failed`() {
        val (e, _) = emblem { throw java.io.IOException("offline") }
        assertNull(e.file())
        assertFalse(cache.exists())
    }

    @Test
    fun `something that is not a png is not cached`() {
        val (e, _) = emblem { "<html>not found</html>".toByteArray() }
        assertNull(e.file())
        assertFalse(cache.exists())
    }

    @Test
    fun `an oversized download is not cached`() {
        val (e, _) = emblem { png + ByteArray(GameEmblem.MAX_BYTES) }
        assertNull(e.file())
        assertFalse(cache.exists())
    }
}
