package rimmods.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import rimmods.scan.AboutInfo
import rimmods.scan.Dependency
import rimmods.scan.Mod
import rimmods.scan.PackageId

class PresetTest {
    private fun id(s: String) = PackageId.of(s)
    private fun ids(vararg s: String) = s.map(PackageId::of)

    private fun mod(packageId: String, name: String, workshopId: String? = null, deps: List<Dependency> = emptyList()) = Mod(
        about = AboutInfo(
            packageId = id(packageId), packageIdOriginal = packageId, name = name, authors = emptyList(),
            description = "", supportedVersions = emptyList(), dependencies = deps,
            loadAfter = emptyList(), loadBefore = emptyList(),
            forceLoadAfter = emptyList(), forceLoadBefore = emptyList(), incompatibleWith = emptyList(),
        ),
        workshopId = workshopId,
        folder = "/mods/$packageId",
    )

    private val onDisk = listOf(
        mod("ludeon.rimworld", "Core", workshopId = "294100"),
        mod("ludeon.rimworld.royalty", "Royalty"),
        mod(
            "a.mod", "Alpha", "100",
            deps = listOf(
                Dependency(id("brrainz.harmony"), "Harmony", "2009463077"),
                Dependency(id("gone.lib"), "Gone Lib", "555"),
                Dependency(id("nolink.lib"), "No Link"),
            ),
        ),
        mod("a.mod.ru", "Alpha RU", "777"),
        mod("brrainz.harmony", "Harmony", "2009463077"),
        mod("local.mod", "Local thing"),
    ).associateBy { it.packageId }

    private fun plan(selected: List<String>) =
        ActivationPlan.of(ids(*selected.toTypedArray()), onDisk, mapOf(id("a.mod.ru") to ids("a.mod")))

    @Test
    fun `a resolved list becomes RimDroid's preset JSON, version 1`() {
        val result = Preset.of("  Solo ", plan(listOf("a.mod", "local.mod", "ludeon.rimworld.royalty")), onDisk)
        val golden = javaClass.getResource("/rimdroid/preset-v1.json")!!.readText()
        assertEquals(golden.trim(), result.preset.toJson().trim())
    }

    @Test
    fun `missing dependencies - sent before their first requirer when the id is known, else left out`() {
        val result = Preset.of("Solo", plan(listOf("a.mod")), onDisk)
        val sent = result.preset.mods.map { it.packageId }
        assertEquals(listOf("ludeon.rimworld", "gone.lib", "a.mod", "a.mod.ru", "brrainz.harmony"), sent)
        assertEquals(ids("gone.lib"), result.missingSent)
        assertEquals(ids("nolink.lib"), result.missingLeftOut)
    }

    @Test
    fun `mods the phone cannot download are listed, Core and DLCs are not`() {
        val result = Preset.of("Solo", plan(listOf("local.mod", "ludeon.rimworld.royalty")), onDisk)
        assertEquals(ids("local.mod"), result.noWorkshopId)
    }

    @Test
    fun `a missing selected mod is left out`() {
        val result = Preset.of("Solo", plan(listOf("local.mod", "gone.mod")), onDisk)
        assertEquals(listOf("ludeon.rimworld", "local.mod"), result.preset.mods.map { it.packageId })
    }

    @Test
    fun `a load order cycle does not block, the initial order is sent`() {
        val cyclic = onDisk + listOf(
            mod("x.mod", "X").let { it.copy(about = it.about.copy(loadAfter = ids("y.mod"))) },
            mod("y.mod", "Y").let { it.copy(about = it.about.copy(loadAfter = ids("x.mod"))) },
        ).associateBy { it.packageId }
        val p = ActivationPlan.of(ids("y.mod", "x.mod"), cyclic, emptyMap())
        assertEquals(listOf("ludeon.rimworld", "x.mod", "y.mod"), Preset.of("C", p, cyclic).preset.mods.map { it.packageId })
    }

    @Test
    fun `without a scanned game folder Core is named by its id`() {
        val noGame = onDisk - id("ludeon.rimworld") - id("ludeon.rimworld.royalty")
        val p = ActivationPlan.of(ids("local.mod"), noGame, emptyMap())
        assertEquals(PresetEntry("ludeon.rimworld", "ludeon.rimworld", ""), Preset.of("S", p, noGame).preset.mods.first())
    }

    @Test
    fun `the name must not be empty`() {
        assertFailsWith<IllegalArgumentException> { Preset.of("  ", plan(listOf("a.mod")), onDisk) }
    }

    @Test
    fun `file names keep only safe characters`() {
        assertEquals("Solo.json", Preset.fileName("Solo"))
        assertEquals("Co-op_2_v1.6.json", Preset.fileName(" Co-op 2 v1.6 "))
        assertEquals("______.json", Preset.fileName("Сборка"))
        assertEquals("a_b_c_d_.json", Preset.fileName("a;b`c\$d'"))
    }
}
