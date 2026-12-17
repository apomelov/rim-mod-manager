package rimmods.api

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.http.content.staticResources
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.response.respondFile
import io.ktor.server.routing.RoutingCall
import io.ktor.server.request.receive
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.Serializable
import rimmods.Settings
import rimmods.library.LibraryEditException
import rimmods.phone.AdbException
import rimmods.library.LibraryFileException
import rimmods.library.LoadedLibrary
import rimmods.library.LibraryStore
import rimmods.library.LibrarySync
import rimmods.library.LibraryView
import rimmods.scan.GameVersion
import rimmods.scan.Mod
import rimmods.scan.PackageId
import rimmods.export.ModsConfigWriteException
import rimmods.library.BuildEdits
import rimmods.scan.Leftovers
import rimmods.scan.LeftoverException
import rimmods.scan.ScanProblem
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

@Serializable
data class ModsResponse(val gameVersion: GameVersion, val mods: List<Mod>, val problems: List<ScanProblem>)

@Serializable
data class LibraryResponse(
    val gameVersion: GameVersion,
    val library: LibraryView,
    /** Translation marks: translation packageId → the packageIds it translates. */
    val translations: Map<String, List<String>>,
    /** Scan problems and library-file problems. */
    val problems: List<Problem>,
    val builds: List<BuildView> = emptyList(),
    /** The open tab (resolved: an unknown stored name falls back to the first build); null when there are no builds. */
    val currentBuild: String? = null,
    /** Builds in the game; later changes come by long polling `/api/game-status`. */
    val gameStatus: GameStatusView = GameStatusView(),
)

@Serializable
data class BuildView(val name: String, val mods: List<String>)

@Serializable
data class Problem(
    val message: String,
    /** Set for a mods-folder entry the app may delete (see [Leftovers]): its path. */
    val removableFolder: String? = null,
)

@Serializable
data class DeleteLeftoverRequest(val folder: String)

@Serializable
data class ErrorResponse(val error: String)

fun Application.module(settings: Settings) = module(AppState(settings))

fun Application.module(state: AppState) {
    monitor.subscribe(ApplicationStopped) { state.gameStatus.close() }
    install(ContentNegotiation) { json() }
    install(StatusPages) {
        exception<LibraryFileException> { call, e ->
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("${state.settingsOrNull()?.libraryFile}: ${e.message}"))
        }
        exception<ModsConfigWriteException> { call, e ->
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse(e.message ?: "Cannot write ModsConfig.xml"))
        }
        exception<NotConfiguredException> { call, e ->
            call.respond(HttpStatusCode.Conflict, ErrorResponse(e.message ?: "Not set up"))
        }
        exception<LeftoverException> { call, e ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(e.message ?: "Cannot delete"))
        }
        exception<AdbException> { call, e ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(e.message ?: "adb failed"))
        }
        exception<LibraryEditException> { call, e ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse(e.message ?: "Edit rejected"))
        }
    }
    routing {
        get("/api/mods") {
            val s = state.current()
            call.respond(ModsResponse(s.gameVersion, s.scan.mods, s.scan.problems))
        }
        get("/api/mods/{packageId}") {
            val mod = call.mod(state) ?: return@get call.respond(HttpStatusCode.NotFound)
            call.respond(mod)
        }
        // Only files resolved by the scan are served, never a client-supplied path.
        get("/api/mods/{packageId}/preview") { call.respondImage(call.mod(state)?.preview) }
        get("/api/mods/{packageId}/icon") { call.respondImage(call.mod(state)?.icon) }
        // The game's emblem for the Apply button: 404 when it cannot be downloaded, the client then draws its own.
        get("/api/game-emblem") { call.respondImage(withContext(Dispatchers.IO) { state.emblem.file() }?.toString()) }
        get("/api/library") {
            state.rescan()
            call.respond(libraryResponse(state, LibraryStore.load(state.settings().libraryFile)))
        }
        // Long poll: answers once the status version differs from `after`, or after a timeout; without `after`, at once.
        get("/api/game-status") {
            val after = call.request.queryParameters["after"]?.toLongOrNull()
            call.respond(if (after == null) state.gameStatus.current() else state.gameStatus.await(after, 25.seconds))
        }
        libraryEditRoutes(state)
        applyRoutes(state)
        phoneRoutes(state)
        translationRoutes(state)
        setupRoutes(state)
        post("/api/leftovers/delete") {
            val r = call.receive<DeleteLeftoverRequest>()
            Leftovers.delete(state.settings().modsDirs, r.folder)
            state.rescan()
            call.respond(libraryResponse(state, LibraryStore.load(state.settings().libraryFile)))
        }
        // Client build, present only in the fat jar; in development Vite serves the client.
        staticResources("/", "static")
    }
}

fun libraryResponse(state: AppState, loaded: LoadedLibrary): LibraryResponse {
    val s = state.current()
    return LibraryResponse(
        gameVersion = s.gameVersion,
        library = LibrarySync.view(loaded.library, s.scan.mods, s.game),
        translations = loaded.library.translations.map { (k, v) -> k.value to v.map { it.value } }.toMap(),
        problems = s.scan.problems.map {
            Problem("${it.folder}: ${it.message}", removableFolder = if (it.texturesOnly) it.folder else null)
        } + loaded.problems.map { Problem(it) },
        builds = loaded.library.builds.map { b -> BuildView(b.name, b.mods.map { it.value }) },
        currentBuild = BuildEdits.current(loaded.library)?.name,
        gameStatus = state.gameStatus.recompute(loaded.library),
    )
}

private fun RoutingCall.mod(state: AppState): Mod? =
    parameters["packageId"]?.let { state.current().byId[PackageId.of(it)] }

private suspend fun RoutingCall.respondImage(path: String?) {
    val file = path?.let(::File)?.takeIf { it.isFile }
    if (file == null) respond(HttpStatusCode.NotFound) else respondFile(file)
}
