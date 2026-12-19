package rimmods.api

import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import rimmods.Settings

class ApiTest {
    @TempDir
    lateinit var dir: Path

    private val json = Json { ignoreUnknownKeys = true }

    private fun settings(): Settings {
        val mods = dir.resolve("mods")
        for ((folder, id, name) in listOf(Triple("1", "a.mod", "Alpha"), Triple("2", "a.mod.ru", "Alpha RU"))) {
            val about = mods.resolve(folder).resolve("About").createDirectories()
            about.resolve("About.xml").writeText("<ModMetaData><packageId>$id</packageId><name>$name</name></ModMetaData>")
        }
        val modsConfig = dir.resolve("ModsConfig.xml")
        modsConfig.writeText("<ModsConfigData><version>1.6.1 rev1</version><activeMods/></ModsConfigData>")
        return Settings(configDir = dir.resolve("cfg"), gameDir = null, gameConfigDir = modsConfig.parent, workshopDir = mods, port = 0)
    }

    @Test
    fun `edits go through to the file and come back as a library view`() = testApplication {
        val settings = settings()
        application { module(settings) }

        suspend fun post(path: String, body: String) = client.post(path) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        val first = json.decodeFromString<LibraryResponse>(client.get("/api/library").bodyAsText())
        assertEquals(listOf("a.mod", "a.mod.ru"), first.library.sortout.map { it.packageId.value })

        assertEquals(HttpStatusCode.OK, post("/api/library/create-folder", """{"parent":"UI","name":"Tabs"}""").status)
        assertEquals(HttpStatusCode.OK, post("/api/library/move-mods", """{"mods":["A.Mod"],"to":"UI/Tabs"}""").status)
        val last = post("/api/library/mark-translation", """{"translation":"a.mod.ru","originals":["a.mod"]}""")
        val view = json.decodeFromString<LibraryResponse>(last.bodyAsText())

        assertEquals(emptyList(), view.library.sortout)
        val tabs = view.library.folders.first { it.name == "UI" }.folders.single()
        assertEquals("a.mod.ru", tabs.mods.single().translations.single().packageId.value)
        assertEquals(mapOf("a.mod.ru" to listOf("a.mod")), view.translations)

        val file = settings.libraryFile.readText()
        assertTrue("Tabs" in file && "a.mod.ru:" in file, file)
    }

    @Test
    fun `a rejected edit is a 400 with a message and changes nothing`() = testApplication {
        val settings = settings()
        application { module(settings) }
        client.get("/api/library")
        val before = settings.libraryFile.readText()

        val r = client.post("/api/library/create-folder") {
            contentType(ContentType.Application.Json)
            setBody("""{"name":"UI"}""")
        }
        assertEquals(HttpStatusCode.BadRequest, r.status)
        assertTrue("UI" in r.bodyAsText())
        assertEquals(before, settings.libraryFile.readText())
    }

    @Test
    fun `a leftover folder with only dds textures can be deleted, nothing else can`() = testApplication {
        val settings = settings()
        val leftover = settings.workshopDir!!.resolve("3").resolve("Textures").createDirectories()
        leftover.resolve("x.dds").writeText("dds")
        application { module(settings) }

        suspend fun delete(folder: String) = client.post("/api/leftovers/delete") {
            contentType(ContentType.Application.Json)
            setBody("""{"folder":"$folder"}""")
        }

        val first = json.decodeFromString<LibraryResponse>(client.get("/api/library").bodyAsText())
        val leftoverPath = settings.workshopDir!!.resolve("3").toString()
        assertEquals(listOf(leftoverPath), first.problems.mapNotNull { it.removableFolder })

        assertEquals(HttpStatusCode.BadRequest, delete(settings.workshopDir!!.resolve("1").toString()).status) // a real mod
        assertEquals(HttpStatusCode.BadRequest, delete(settings.workshopDir!!.resolve("3/../1").toString()).status)
        assertEquals(HttpStatusCode.BadRequest, delete("3").status) // not a path
        assertEquals(HttpStatusCode.BadRequest, delete(dir.resolve("elsewhere").toString()).status)
        assertTrue(settings.workshopDir!!.resolve("1").exists())

        val r = delete(leftoverPath)
        assertEquals(HttpStatusCode.OK, r.status)
        assertFalse(settings.workshopDir!!.resolve("3").exists())
        assertEquals(emptyList(), json.decodeFromString<LibraryResponse>(r.bodyAsText()).problems)
    }

    @Test
    fun `build tabs - create, select mods, duplicate, switch`() = testApplication {
        val settings = settings()
        application { module(settings) }

        suspend fun post(path: String, body: String): LibraryResponse {
            val r = client.post(path) {
                contentType(ContentType.Application.Json)
                setBody(body)
            }
            assertEquals(HttpStatusCode.OK, r.status, r.bodyAsText())
            return json.decodeFromString(r.bodyAsText())
        }

        post("/api/builds/create", """{"name":"Solo"}""")
        post("/api/builds/select", """{"build":"Solo","mods":["A.Mod"],"selected":true}""")
        val dup = post("/api/builds/duplicate", """{"name":"Solo"}""")
        assertEquals(listOf(BuildView("Solo", listOf("a.mod")), BuildView("Solo copy", listOf("a.mod"))), dup.builds)
        assertEquals("Solo copy", dup.currentBuild)

        val switched = post("/api/builds/current", """{"name":"Solo"}""")
        assertEquals("Solo", switched.currentBuild)
        assertTrue("currentBuild: Solo" in settings.libraryFile.readText())
    }

    @Test
    fun `apply - preview, then write the sorted list with a backup`() = testApplication {
        val settings = settings()
        val before = settings.modsConfigFile.readText()
        application { module(settings) }

        suspend fun post(path: String, body: String) = client.post(path) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        post("/api/builds/create", """{"name":"Solo"}""")
        post("/api/builds/select", """{"build":"Solo","mods":["a.mod"],"selected":true}""")
        post("/api/library/mark-translation", """{"translation":"a.mod.ru","originals":["a.mod"]}""")

        val preview = json.decodeFromString<ApplyPreview>(client.get("/api/builds/apply?build=Solo").bodyAsText())
        assertEquals(listOf("ludeon.rimworld", "a.mod", "a.mod.ru"), preview.plan.order.map { it.value })
        assertEquals(before, settings.modsConfigFile.readText()) // preview writes nothing

        val r = post("/api/builds/apply", """{"build":"Solo"}""")
        assertEquals(HttpStatusCode.OK, r.status, r.bodyAsText())
        val written = rimmods.scan.ModsConfigReader.read(settings.modsConfigFile)
        assertEquals(listOf("ludeon.rimworld", "a.mod", "a.mod.ru"), written.activeMods.map { it.value })
        assertEquals("1.6.1 rev1", written.version)
        assertEquals(listOf(before), settings.backupDir.toFile().listFiles()!!.map { it.readText() })
    }

    @Test
    fun `game status - apply turns the build exact, a reorder on disk turns it same set, long polling reports both`() = testApplication {
        val settings = settings()
        application { module(settings) }

        suspend fun post(path: String, body: String) = client.post(path) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }
        suspend fun poll(after: Long) = json.decodeFromString<GameStatusView>(client.get("/api/game-status?after=$after").bodyAsText())

        post("/api/builds/create", """{"name":"Solo"}""")
        val edited = json.decodeFromString<LibraryResponse>(
            post("/api/builds/select", """{"build":"Solo","mods":["a.mod"],"selected":true}""").bodyAsText(),
        )
        assertEquals(emptyMap(), edited.gameStatus.builds)

        post("/api/builds/apply", """{"build":"Solo"}""")
        val applied = poll(edited.gameStatus.version)
        assertEquals(mapOf("Solo" to rimmods.export.GameStatus.Match.EXACT), applied.builds.mapValues { it.value.match })

        // Changed elsewhere (e.g. in the game): same mods, other order.
        settings.modsConfigFile.writeText(
            "<ModsConfigData><version>1.6.1 rev1</version><activeMods><li>a.mod</li><li>ludeon.rimworld</li></activeMods></ModsConfigData>",
        )
        val reordered = poll(applied.version)
        assertEquals(mapOf("Solo" to rimmods.export.GameStatus.Match.SAME_SET), reordered.builds.mapValues { it.value.match })

        // An edit answers with the status right away, no polling needed.
        val unselected = json.decodeFromString<LibraryResponse>(
            post("/api/builds/select", """{"build":"Solo","mods":["a.mod"],"selected":false}""").bodyAsText(),
        )
        assertEquals(
            mapOf("Solo" to rimmods.export.GameStatus.BuildMatch(rimmods.export.GameStatus.Match.CLOSE, added = listOf(rimmods.scan.PackageId.of("a.mod")))),
            unselected.gameStatus.builds,
        )
        assertTrue(unselected.gameStatus.version > reordered.version)
    }

    @Test
    fun `update from the game - preview changes nothing, confirm brings the build to the game list`() = testApplication {
        val settings = settings()
        settings.modsConfigFile.writeText(
            "<ModsConfigData><version>1.6.1 rev1</version><activeMods><li>ludeon.rimworld</li><li>a.mod.ru</li></activeMods></ModsConfigData>",
        )
        application { module(settings) }

        suspend fun post(path: String, body: String) = client.post(path) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        post("/api/builds/create", """{"name":"Solo"}""")
        val before = json.decodeFromString<LibraryResponse>(
            post("/api/builds/select", """{"build":"Solo","mods":["a.mod"],"selected":true}""").bodyAsText(),
        )
        assertEquals(rimmods.export.GameStatus.Match.CLOSE, before.gameStatus.builds.getValue("Solo").match)

        val preview = json.decodeFromString<rimmods.export.UpdateFromGame.Plan>(client.get("/api/builds/update-from-game?build=Solo").bodyAsText())
        assertEquals(listOf("a.mod.ru"), preview.select.map { it.value })
        assertEquals(listOf("a.mod"), preview.unselect.map { it.value })
        assertTrue(preview.matchesAfter)
        assertTrue("a.mod\n" in settings.libraryFile.readText()) // preview writes nothing

        val after = json.decodeFromString<LibraryResponse>(post("/api/builds/update-from-game", """{"name":"Solo"}""").bodyAsText())
        assertEquals(listOf("a.mod.ru"), after.builds.single { it.name == "Solo" }.mods)
        assertEquals(rimmods.export.GameStatus.Match.EXACT, after.gameStatus.builds.getValue("Solo").match)

        assertEquals(HttpStatusCode.BadRequest, post("/api/builds/update-from-game", """{"name":"Nope"}""").status)
    }

    @Test
    fun `a build from the game's mod list, translations left out, missing mods reported`() = testApplication {
        val settings = settings()
        settings.modsConfigFile.writeText(
            "<ModsConfigData><version>1.6.1 rev1</version><activeMods>" +
                "<li>ludeon.rimworld</li><li>a.mod</li><li>a.mod.ru</li><li>gone.mod</li>" +
                "</activeMods></ModsConfigData>",
        )
        val before = settings.modsConfigFile.readText()
        application { module(settings) }

        suspend fun post(path: String, body: String) = client.post(path) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        post("/api/library/mark-translation", """{"translation":"a.mod.ru","originals":["a.mod"]}""")
        val r = post("/api/builds/import-game", """{"name":"From game"}""")
        assertEquals(HttpStatusCode.OK, r.status, r.bodyAsText())
        val imported = json.decodeFromString<ImportGameResponse>(r.bodyAsText())
        assertEquals(listOf(BuildView("From game", listOf("a.mod"))), imported.library.builds)
        assertEquals("From game", imported.library.currentBuild)
        assertEquals(1, imported.translations)
        assertEquals(listOf("gone.mod"), imported.missing)
        assertEquals(before, settings.modsConfigFile.readText())
    }

    @Test
    @EnabledOnOs(OS.LINUX, OS.MAC)
    fun `send to phone - adb path is checked and saved, preview, then push and open RimDroid`() = testApplication {
        val settings = settings()
        application { module(settings) }
        val log = dir.resolve("adb.log")
        val pushed = dir.resolve("pushed.json")
        val fakeAdb = dir.resolve("sdk/adb").also { it.parent.createDirectories() }
        fakeAdb.writeText(
            """
            |#!/bin/sh
            |echo "$*" >> '$log'
            |case "$*" in
            |  devices) printf 'List of devices attached\nSER1\tdevice\n' ;;
            |  *"pm path"*) echo package:/data/app/base.apk ;;
            |  *push*) cp "$4" '$pushed'; echo '1 file pushed' ;;
            |  *"am start"*) echo 'Starting: Intent { cmp=com.rimdroid/.PresetImportActivity }' ;;
            |esac
            |""".trimMargin(),
        )

        suspend fun post(path: String, body: String) = client.post(path) {
            contentType(ContentType.Application.Json)
            setBody(body)
        }

        val notExec = dir.resolve("plain").also { it.writeText("") }
        assertEquals(HttpStatusCode.BadRequest, post("/api/phone/adb", """{"path":"$notExec"}""").status)
        assertFalse("adbPath" in Settings.file(settings.configDir).let { if (it.exists()) it.readText() else "" })

        fakeAdb.toFile().setExecutable(true)
        val saved = json.decodeFromString<AdbStatus>(post("/api/phone/adb", """{"path":"$fakeAdb"}""").bodyAsText())
        assertEquals(AdbStatus(fakeAdb.toString(), fakeAdb.toString(), null), saved)
        assertTrue("adbPath: $fakeAdb" in Settings.file(settings.configDir).readText())

        val devices = json.decodeFromString<DevicesResponse>(client.get("/api/phone/devices").bodyAsText())
        assertEquals(listOf(rimmods.phone.Device("SER1", "device")), devices.devices)

        post("/api/builds/create", """{"name":"Solo run"}""")
        post("/api/builds/select", """{"build":"Solo run","mods":["a.mod"],"selected":true}""")
        val preview = json.decodeFromString<PresetPreview>(client.get("/api/builds/preset?build=Solo%20run").bodyAsText())
        assertEquals("Solo_run.json", preview.file)
        assertEquals(2, preview.entries)
        assertEquals(emptyList(), preview.noWorkshopId) // a.mod is Workshop folder "1"

        val r = post("/api/builds/send", """{"build":"Solo run"}""")
        assertEquals(HttpStatusCode.OK, r.status, r.bodyAsText())
        assertEquals(SendResult("Solo run", "Solo_run.json", 2), json.decodeFromString<SendResult>(r.bodyAsText()))
        val preset = json.decodeFromString<rimmods.export.Preset>(pushed.readText())
        assertEquals("Solo run", preset.name)
        assertEquals(listOf("ludeon.rimworld" to "", "a.mod" to "1"), preset.mods.map { it.packageId to it.workshopId })
        val calls = log.readText().lines()
        assertTrue(calls.any { it.startsWith("-s SER1 push ") && it.endsWith(" /sdcard/Download/RimDroid/presets/Solo_run.json") }, calls.toString())
        assertTrue("-s SER1 shell am start -n com.rimdroid/.PresetImportActivity --es file Solo_run.json" in calls, calls.toString())
    }

    @Test
    fun `a blocked build is not written`() = testApplication {
        val settings = settings()
        settings.workshopDir!!.resolve("3").resolve("About").createDirectories().resolve("About.xml")
            .writeText("<ModMetaData><packageId>needs.lib</packageId><modDependencies><li><packageId>no.lib</packageId></li></modDependencies></ModMetaData>")
        val before = settings.modsConfigFile.readText()
        application { module(settings) }
        client.post("/api/builds/create") { contentType(ContentType.Application.Json); setBody("""{"name":"B"}""") }
        client.post("/api/builds/select") { contentType(ContentType.Application.Json); setBody("""{"build":"B","mods":["needs.lib"],"selected":true}""") }

        val preview = json.decodeFromString<ApplyPreview>(client.get("/api/builds/apply?build=B").bodyAsText())
        assertTrue(preview.blocked)
        val r = client.post("/api/builds/apply") { contentType(ContentType.Application.Json); setBody("""{"build":"B"}""") }
        assertEquals(HttpStatusCode.BadRequest, r.status)
        assertEquals(before, settings.modsConfigFile.readText())
    }

    @Test
    fun `translation suggestions for Sortout`() = testApplication {
        val settings = settings()
        val orig = settings.workshopDir!!.resolve("1")
        orig.resolve("Defs").createDirectories().resolve("D.xml").writeText("<Defs><ThingDef><defName>Gun</defName></ThingDef><ThingDef><defName>Axe</defName></ThingDef></Defs>")
        val ru = settings.workshopDir!!.resolve("2").resolve("Languages").resolve("Russian").resolve("DefInjected").resolve("ThingDef").createDirectories()
        ru.resolve("T.xml").writeText("<LanguageData><Gun.label>пушка</Gun.label><Axe.label>топор</Axe.label></LanguageData>")
        application { module(settings) }

        val r = json.decodeFromString<SuggestionsResponse>(client.get("/api/translations/suggestions").bodyAsText())
        val s = r.suggestions.single()
        assertEquals("a.mod.ru", s.translation.value)
        assertEquals(listOf("a.mod"), s.originals.map { it.packageId.value })
    }

    @Test
    fun `not set up - library is a 409, setup saves settings and the library works`() = testApplication {
        val configured = settings()
        val state = AppState(dir.resolve("fresh"), null)
        application { module(state) }

        assertEquals(HttpStatusCode.Conflict, client.get("/api/library").status)
        val setup = json.decodeFromString<SetupResponse>(client.get("/api/setup").bodyAsText())
        assertFalse(setup.configured)

        // The temp game config has ModsConfig.xml but there is no game folder: saving is refused.
        val paths = """{"gameConfigDir":"${configured.gameConfigDir}","workshopDir":"${configured.workshopDir}","libraryFile":"${dir.resolve("fresh/library.yaml")}"}"""
        val refused = client.post("/api/setup") { contentType(ContentType.Application.Json); setBody(paths) }
        assertEquals(HttpStatusCode.BadRequest, refused.status)

        val game = dir.resolve("game")
        game.resolve("Data/Core/About").createDirectories().resolve("About.xml").writeText("<ModMetaData><packageId>Ludeon.RimWorld</packageId></ModMetaData>")
        val ok = client.post("/api/setup") { contentType(ContentType.Application.Json); setBody(paths.replace("{", "{\"gameDir\":\"$game\",")) }
        assertEquals(HttpStatusCode.OK, ok.status, ok.bodyAsText())
        assertTrue(rimmods.Settings.file(dir.resolve("fresh")).toFile().exists())
        assertEquals(HttpStatusCode.OK, client.get("/api/library").status)
    }
}
