package rimmods.phone

import java.io.File
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import org.junit.jupiter.api.io.TempDir
import rimmods.export.Preset
import rimmods.export.PresetEntry

class AdbTest {
    @TempDir
    lateinit var dir: Path

    private val adb = Path.of("/sdk/adb")
    private val preset = Preset(1, "Solo", listOf(PresetEntry("ludeon.rimworld", "Core", "")))

    /** Answers by the command's tail after `adb [-s serial]`; records every call and what was pushed. */
    private class FakeRunner(val answers: Map<String, CommandResult>) : CommandRunner {
        val calls = mutableListOf<List<String>>()
        var pushed: String? = null

        override fun run(command: List<String>): CommandResult {
            calls += command
            val args = command.drop(1).let { if (it.firstOrNull() == "-s") it.drop(2) else it }
            if (args.first() == "push") pushed = File(args[1]).readText()
            val key = answers.keys.firstOrNull { args.joinToString(" ").startsWith(it) } ?: error("Unexpected: $command")
            return answers.getValue(key)
        }
    }

    private fun ok(output: String = "") = CommandResult(0, output)

    private val oneDevice = ok("List of devices attached\nR58M123\tdevice\n\n")
    private val happy = mapOf(
        "devices" to oneDevice,
        "shell pm path com.rimdroid" to ok("package:/data/app/com.rimdroid-1/base.apk\n"),
        "push" to ok("1 file pushed"),
        "shell am start" to ok("Starting: Intent { cmp=com.rimdroid/.PresetImportActivity (has extras) }\n"),
    )

    // --- devices ---

    @Test
    fun `devices are parsed, daemon chatter skipped`() {
        val runner = FakeRunner(
            mapOf(
                "devices" to ok(
                    "* daemon not running; starting now at tcp:5037\n* daemon started successfully\n" +
                        "List of devices attached\nR58M123\tdevice\n192.168.1.5:5555\tunauthorized\n",
                ),
            ),
        )
        assertEquals(listOf(Device("R58M123", "device"), Device("192.168.1.5:5555", "unauthorized")), Adb(adb, runner).devices())
        assertEquals(listOf(listOf("/sdk/adb", "devices")), runner.calls)
    }

    @Test
    fun `no phone, an unauthorized one, several - each is an error unless a serial is given`() {
        fun choose(devices: String, serial: String? = null) = Adb(adb, FakeRunner(mapOf("devices" to ok("List of devices attached\n$devices")))).device(serial)

        assertTrue("No phone" in assertFailsWith<AdbException> { choose("") }.message!!)
        assertTrue("allow USB debugging" in assertFailsWith<AdbException> { choose("A\tunauthorized\n") }.message!!)
        assertTrue("Several" in assertFailsWith<AdbException> { choose("A\tdevice\nB\tdevice\n") }.message!!)
        assertEquals("B", choose("A\tdevice\nB\tdevice\n", "B"))
        assertTrue("not connected" in assertFailsWith<AdbException> { choose("A\tdevice\n", "C") }.message!!)
        assertTrue("allow USB debugging" in assertFailsWith<AdbException> { choose("A\tunauthorized\n", "A") }.message!!)
    }

    // --- send ---

    @Test
    fun `send - the exact adb command lines, and the preset as pushed`() {
        val runner = FakeRunner(happy)
        val file = Adb(adb, runner).send(preset, "Solo.json", serial = null)
        assertEquals("Solo.json", file)
        assertEquals(listOf("/sdk/adb", "devices"), runner.calls[0])
        assertEquals(listOf("/sdk/adb", "-s", "R58M123", "shell", "pm", "path", "com.rimdroid"), runner.calls[1])
        val push = runner.calls[2]
        assertEquals(listOf("/sdk/adb", "-s", "R58M123", "push"), push.take(4))
        assertEquals("/sdcard/Download/RimDroid/presets/Solo.json", push[5])
        assertEquals(
            listOf("/sdk/adb", "-s", "R58M123", "shell", "am", "start", "-n", "com.rimdroid/.PresetImportActivity", "--es", "file", "Solo.json"),
            runner.calls[3],
        )
        assertEquals(preset.toJson(), runner.pushed)
        assertTrue(!File(push[4]).exists(), "temp file is deleted")
    }

    @Test
    fun `send - RimDroid not installed`() {
        val runner = FakeRunner(happy + ("shell pm path com.rimdroid" to ok("")))
        assertTrue("not installed" in assertFailsWith<AdbException> { Adb(adb, runner).send(preset, "Solo.json", null) }.message!!)
        assertEquals(2, runner.calls.size)
    }

    @Test
    fun `send - a failed push is reported with adb's output`() {
        val runner = FakeRunner(happy + ("push" to CommandResult(1, "adb: error: failed to copy: Permission denied")))
        assertTrue("Permission denied" in assertFailsWith<AdbException> { Adb(adb, runner).send(preset, "Solo.json", null) }.message!!)
    }

    @Test
    fun `send - am start errors, by exit code or by Error in the output`() {
        val old = FakeRunner(happy + ("shell am start" to ok("Error: Activity class {com.rimdroid/.PresetImportActivity} does not exist.")))
        assertTrue("does not exist" in assertFailsWith<AdbException> { Adb(adb, old).send(preset, "Solo.json", null) }.message!!)
        val failed = FakeRunner(happy + ("shell am start" to CommandResult(255, "boom")))
        assertTrue("boom" in assertFailsWith<AdbException> { Adb(adb, failed).send(preset, "Solo.json", null) }.message!!)
    }

    @Test
    fun `send refuses an unsafe file name`() {
        assertFailsWith<IllegalArgumentException> { Adb(adb, FakeRunner(happy)).send(preset, "a;reboot.json", null) }
        assertFailsWith<IllegalArgumentException> { Adb(adb, FakeRunner(happy)).send(preset, "../x.json", null) }
    }

    // --- finding adb ---

    private fun executable(name: String): Path =
        dir.resolve(name).also { it.parent.createDirectories(); it.writeText("#!/bin/sh\n"); it.toFile().setExecutable(true) }

    @Test
    fun `adb from the setting, which must be an executable file`() {
        val set = executable("sdk/adb")
        assertEquals(AdbLookup(set, null), AdbLocator.find(set, pathEnv = null))

        val plain = dir.resolve("plain").also { it.writeText("") }
        val notExec = AdbLocator.find(plain, pathEnv = executable("bin/adb").parent.toString())
        assertEquals(null, notExec.path) // no fallback to PATH when the setting is wrong
        assertTrue("not an executable file" in notExec.problem!!)
        assertTrue("not an executable file" in AdbLocator.find(dir.resolve("gone"), null).problem!!)
    }

    @Test
    fun `adb from PATH when not set`() {
        val bin = executable("bin/adb").parent
        val path = listOf(dir.resolve("empty").toString(), bin.toString()).joinToString(File.pathSeparator)
        assertEquals(AdbLookup(bin.resolve("adb"), null), AdbLocator.find(null, path))

        val none = AdbLocator.find(null, dir.resolve("empty").toString())
        assertEquals(null, none.path)
        assertTrue("not found" in none.problem!!)
        assertEquals(null, AdbLocator.find(null, null).path)
    }
}
