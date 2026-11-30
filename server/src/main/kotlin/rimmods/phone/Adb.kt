package rimmods.phone

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.serialization.Serializable
import rimmods.export.Preset

/** A user-facing failure of sending to the phone: no phone, RimDroid missing, adb errors. */
class AdbException(message: String) : Exception(message)

data class CommandResult(val exitCode: Int, val output: String)

/** Runs a command (no shell) and returns its exit code and output (stdout and stderr together). */
fun interface CommandRunner {
    fun run(command: List<String>): CommandResult
}

object ProcessRunner : CommandRunner {
    private const val TIMEOUT_SECONDS = 60L

    // Output goes to a file, not a pipe: the adb server started by the first call may inherit the pipe and keep it open.
    override fun run(command: List<String>): CommandResult {
        val out = Files.createTempFile("rmm-adb", ".out")
        try {
            val process = ProcessBuilder(command).redirectErrorStream(true).redirectOutput(out.toFile()).start()
            if (!process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                throw AdbException("${command.drop(1).joinToString(" ")}: no answer in $TIMEOUT_SECONDS s")
            }
            return CommandResult(process.exitValue(), out.readText())
        } catch (e: java.io.IOException) {
            throw AdbException("Cannot run ${command.first()}: ${e.message}")
        } finally {
            Files.deleteIfExists(out)
        }
    }
}

@Serializable
data class Device(val serial: String, val state: String)

/** Where adb is, or why it cannot be used. */
data class AdbLookup(val path: Path?, val problem: String?)

object AdbLocator {
    /** [setting]: `adbPath` from settings.yaml, used alone when set; else `adb` in [pathEnv] (the `PATH` variable). */
    fun find(setting: Path?, pathEnv: String? = System.getenv("PATH")): AdbLookup {
        if (setting != null) {
            return if (isExecutable(setting)) AdbLookup(setting, null)
            else AdbLookup(null, "adbPath ($setting) is not an executable file")
        }
        val names = if (File.separatorChar == '\\') listOf("adb.exe", "adb") else listOf("adb")
        val found = pathEnv.orEmpty().split(File.pathSeparator).filter { it.isNotBlank() }
            .flatMap { dir -> names.map { Path.of(dir, it) } }
            .firstOrNull(::isExecutable)
        return if (found != null) AdbLookup(found, null) else AdbLookup(null, "adb not found in PATH: set its path")
    }

    private fun isExecutable(p: Path) = Files.isRegularFile(p) && Files.isExecutable(p)
}

/** Sending a preset to RimDroid over adb (docs/rimdroid.md, Transport). */
class Adb(private val adb: Path, private val runner: CommandRunner = ProcessRunner) {

    fun devices(): List<Device> {
        val r = run(listOf("devices"))
        if (r.exitCode != 0) throw AdbException("adb devices failed: ${r.output.trim()}")
        return r.output.lines()
            .dropWhile { !it.startsWith("List of devices") }.drop(1)
            .map { it.trim().split(Regex("\\s+")) }
            .filter { it.size >= 2 }
            .map { Device(it[0], it[1]) }
    }

    /** The serial to send to: [serial] if connected and authorised, else the only ready device. */
    fun device(serial: String?): String {
        val all = devices()
        if (serial != null) {
            val d = all.firstOrNull { it.serial == serial } ?: throw AdbException("Phone $serial is not connected")
            if (d.state != "device") throw AdbException(stateProblem(d))
            return serial
        }
        val ready = all.filter { it.state == "device" }
        return when {
            ready.size == 1 -> ready.single().serial
            ready.size > 1 -> throw AdbException("Several phones connected: pick one")
            all.isNotEmpty() -> throw AdbException(stateProblem(all.first()))
            else -> throw AdbException("No phone found: connect it by USB with USB debugging on")
        }
    }

    private fun stateProblem(d: Device) = when (d.state) {
        "unauthorized" -> "Phone ${d.serial}: allow USB debugging on the phone (it asks when connected)"
        else -> "Phone ${d.serial} is ${d.state}"
    }

    /** Pushes [preset] as [fileName] and opens RimDroid's import screen. Returns the file name. */
    fun send(preset: Preset, fileName: String, serial: String?): String {
        // Checked again here: the name reaches `adb shell`, which runs it through the device's shell.
        require(fileName.matches(SAFE_FILE) && fileName != "." && fileName != "..") { "Unsafe preset file name: $fileName" }
        val s = device(serial)

        val pm = run(listOf("-s", s, "shell", "pm", "path", PACKAGE))
        if (pm.exitCode != 0 || "package:" !in pm.output) throw AdbException("RimDroid is not installed on phone $s")

        val tmp = Files.createTempFile("rmm-preset", ".json")
        try {
            tmp.writeText(preset.toJson())
            val push = run(listOf("-s", s, "push", tmp.toString(), "$PRESETS_DIR/$fileName"))
            if (push.exitCode != 0) throw AdbException("adb push failed: ${push.output.trim()}")
        } finally {
            Files.deleteIfExists(tmp)
        }

        val start = run(listOf("-s", s, "shell", "am", "start", "-n", "$PACKAGE/.PresetImportActivity", "--es", "file", fileName))
        if (start.exitCode != 0 || "Error:" in start.output) {
            throw AdbException("RimDroid did not open its import screen (an old version?): ${start.output.trim()}")
        }
        return fileName
    }

    private fun run(args: List<String>) = runner.run(listOf(adb.toString()) + args)

    companion object {
        const val PACKAGE = "com.rimdroid"
        const val PRESETS_DIR = "/sdcard/Download/RimDroid/presets"
        private val SAFE_FILE = Regex("[A-Za-z0-9._-]+")
    }
}
