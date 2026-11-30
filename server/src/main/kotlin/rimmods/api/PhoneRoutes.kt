package rimmods.api

import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import kotlin.io.path.Path
import kotlinx.serialization.Serializable
import rimmods.Settings
import rimmods.export.ActivationPlan
import rimmods.export.Preset
import rimmods.library.LibraryEditException
import rimmods.library.LibraryStore
import rimmods.phone.Adb
import rimmods.phone.AdbException
import rimmods.phone.AdbLocator
import rimmods.phone.Device

/** [path]: the adb to use, if usable; [setting]: `adbPath` as saved; [problem]: why sending is not possible. */
@Serializable
data class AdbStatus(val path: String? = null, val setting: String? = null, val problem: String? = null)

@Serializable
data class AdbPathRequest(val path: String)

@Serializable
data class DevicesResponse(val devices: List<Device>)

@Serializable
data class PresetPreview(
    val build: String,
    val plan: ActivationPlan,
    /** The file pushed to the phone. */
    val file: String,
    /** Entries in the preset. */
    val entries: Int,
    /** Dependencies not on the PC, sent with a Workshop id. */
    val missingSent: List<String>,
    /** Dependencies not on the PC, left out (no Workshop id). */
    val missingLeftOut: List<String>,
    /** Sent without a Workshop id: the phone cannot download them. */
    val noWorkshopId: List<String>,
)

@Serializable
data class SendRequest(val build: String, val serial: String? = null)

@Serializable
data class SendResult(val build: String, val file: String, val entries: Int)

/** Sending a build to RimDroid (docs/rimdroid.md). */
fun Route.phoneRoutes(state: AppState) {
    fun lookup() = AdbLocator.find(state.settings().adbPath)

    fun status(): AdbStatus {
        val l = lookup()
        return AdbStatus(l.path?.toString(), state.settings().adbPath?.toString(), l.problem)
    }

    fun adb(): Adb = Adb(lookup().let { it.path ?: throw AdbException(it.problem ?: "adb not found") })

    /** Rescans first, like activation: the preset must match the disk. */
    fun preset(build: String): Pair<ActivationPlan, Preset.Result> {
        val snapshot = state.rescan()
        val library = LibraryStore.load(state.settings().libraryFile).library
        val b = library.builds.firstOrNull { it.name == build } ?: throw LibraryEditException("No build '$build'")
        val plan = ActivationPlan.of(b.mods, snapshot.byId, library.translations)
        return plan to Preset.of(b.name, plan, snapshot.byId)
    }

    get("/api/phone/adb") { call.respond(status()) }

    /** Saves `adbPath` after checking it; an empty path clears it (back to PATH). */
    post("/api/phone/adb") {
        val raw = call.receive<AdbPathRequest>().path.trim()
        val path = raw.takeIf { it.isNotEmpty() }?.let { Path(Settings.expandHome(it)).toAbsolutePath().normalize() }
        if (path != null) {
            val l = AdbLocator.find(path)
            if (l.problem != null) return@post call.respond(HttpStatusCode.BadRequest, ErrorResponse(l.problem))
        }
        val s = state.settings().copy(adbPath = path)
        Settings.save(s)
        state.updateSettings(s)
        call.respond(status())
    }

    get("/api/phone/devices") { call.respond(DevicesResponse(adb().devices())) }

    get("/api/builds/preset") {
        val build = call.request.queryParameters["build"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        val (plan, r) = preset(build)
        call.respond(
            PresetPreview(
                build = build,
                plan = plan,
                file = Preset.fileName(r.preset.name),
                entries = r.preset.mods.size,
                missingSent = r.missingSent.map { it.value },
                missingLeftOut = r.missingLeftOut.map { it.value },
                noWorkshopId = r.noWorkshopId.map { it.value },
            ),
        )
    }

    post("/api/builds/send") {
        val req = call.receive<SendRequest>()
        val adb = adb()
        val (_, r) = preset(req.build)
        val file = adb.send(r.preset, Preset.fileName(r.preset.name), req.serial)
        call.respond(SendResult(req.build, file, r.preset.mods.size))
    }
}
