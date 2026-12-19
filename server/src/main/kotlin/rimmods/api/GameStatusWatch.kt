package rimmods.api

import java.nio.file.ClosedWatchServiceException
import java.nio.file.FileSystems
import java.nio.file.Path
import java.nio.file.StandardWatchEventKinds.ENTRY_CREATE
import java.nio.file.StandardWatchEventKinds.ENTRY_MODIFY
import java.nio.file.StandardWatchEventKinds.OVERFLOW
import java.nio.file.WatchKey
import java.nio.file.WatchService
import kotlin.io.path.isDirectory
import kotlin.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import rimmods.export.GameStatus
import rimmods.library.Library
import rimmods.library.LibraryStore
import rimmods.scan.ModsConfigReader

/** Builds in the game (see [GameStatus]); [version] changes whenever [builds] does, for long polling. */
@Serializable
data class GameStatusView(val version: Long = 0, val builds: Map<String, GameStatus.BuildMatch> = emptyMap())

/**
 * Keeps [GameStatusView] current (requirements, Builds, Game status): recomputed on request, and when
 * `ModsConfig.xml` changes on disk. The folder is watched, not the file: the game (and Apply) replace
 * the file, and a watch on the old one would go quiet.
 */
class GameStatusWatch(private val state: AppState) : AutoCloseable {
    private val status = MutableStateFlow(GameStatusView())

    private var watcher: WatchService? = null
    private var key: WatchKey? = null
    private var watchedDir: Path? = null
    @Volatile private var watchedName: Path? = null

    fun current(): GameStatusView = status.value

    /**
     * Compares every build of [library] (read from disk when null) with the game's mod list; the version
     * changes only when the result does. Any failure (not set up, no ModsConfig.xml) means nothing matches.
     */
    @Synchronized
    fun recompute(library: Library? = null): GameStatusView {
        val settings = state.settingsOrNull() ?: return status.value
        watch(settings.modsConfigFile)
        val builds = runCatching {
            val lib = library ?: LibraryStore.load(settings.libraryFile).library
            val active = ModsConfigReader.read(settings.modsConfigFile).activeMods
            GameStatus.of(lib.builds.associate { it.name to it.mods }, state.current().byId, lib.translations, active)
        }.getOrElse { emptyMap() }
        val old = status.value
        if (builds != old.builds) status.value = GameStatusView(old.version + 1, builds)
        return status.value
    }

    /**
     * Long poll: returns as soon as the version differs from [after], or the current status after [timeout].
     * "Differs", not "is newer": after a server restart the client's version may be ahead.
     */
    suspend fun await(after: Long, timeout: Duration): GameStatusView =
        withTimeoutOrNull(timeout) { status.first { it.version != after } } ?: status.value

    private fun watch(file: Path) {
        val dir = file.parent
        watchedName = file.fileName
        if (dir == watchedDir) return
        key?.cancel()
        key = null
        watchedDir = dir
        if (dir == null || !dir.isDirectory()) return
        val ws = watcher ?: FileSystems.getDefault().newWatchService().also {
            watcher = it
            Thread({ loop(it) }, "modsconfig-watch").apply { isDaemon = true }.start()
        }
        key = dir.register(ws, ENTRY_CREATE, ENTRY_MODIFY)
    }

    private fun loop(ws: WatchService) {
        try {
            while (true) {
                val k = ws.take()
                val relevant = k.pollEvents().any { it.kind() == OVERFLOW || (it.context() as? Path) == watchedName }
                k.reset()
                if (!relevant) continue
                // A write comes as several events (temp file, rename, modify): settle, then recompute once.
                Thread.sleep(SETTLE_MS)
                while (true) {
                    val more = ws.poll() ?: break
                    more.pollEvents()
                    more.reset()
                }
                runCatching { recompute() }
            }
        } catch (_: ClosedWatchServiceException) {
        } catch (_: InterruptedException) {
        }
    }

    override fun close() {
        watcher?.close()
    }

    private companion object {
        const val SETTLE_MS = 300L
    }
}
