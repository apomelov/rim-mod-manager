package rimmods.library

import kotlin.test.Test
import kotlin.test.assertEquals
import rimmods.scan.PackageId

class GameImportTest {
    private fun ids(vararg s: String) = s.map(PackageId::of)

    private val core = "ludeon.rimworld"
    private val royalty = "ludeon.rimworld.royalty"

    @Test
    fun `every active mod on disk is selected, dependencies included, in the game's order`() {
        val r = GameImport.of(
            active = ids(core, "b.lib", "a.content", "c.needs.a"),
            onDisk = ids(core, "a.content", "b.lib", "c.needs.a").toSet(),
            translations = emptyMap(),
        )
        assertEquals(ids("b.lib", "a.content", "c.needs.a"), r.mods)
        assertEquals(emptyList(), r.missing)
    }

    @Test
    fun `Core is left out, DLCs are selected like mods`() {
        val r = GameImport.of(ids(core, royalty, "a.mod"), ids(core, royalty, "a.mod").toSet(), emptyMap())
        assertEquals(ids(royalty, "a.mod"), r.mods)
    }

    @Test
    fun `marked translations are left out, they come back at activation`() {
        val r = GameImport.of(
            active = ids("a.mod", "a.mod.ru", "b.mod.ru"),
            onDisk = ids("a.mod", "a.mod.ru", "b.mod.ru").toSet(),
            translations = mapOf(PackageId.of("a.mod.ru") to ids("a.mod"), PackageId.of("b.mod.ru") to ids("b.mod")),
        )
        assertEquals(ids("a.mod"), r.mods)
        assertEquals(ids("a.mod.ru", "b.mod.ru"), r.translations)
    }

    @Test
    fun `mods not on disk are reported, not selected`() {
        val r = GameImport.of(ids("a.mod", "gone.mod", "gone.dlc.not.ludeon"), ids("a.mod").toSet(), emptyMap())
        assertEquals(ids("a.mod"), r.mods)
        assertEquals(ids("gone.mod", "gone.dlc.not.ludeon"), r.missing)
    }

    @Test
    fun `without a scanned game folder Core and DLCs count as installed`() {
        val r = GameImport.of(ids(core, royalty, "a.mod"), ids("a.mod").toSet(), emptyMap())
        assertEquals(ids(royalty, "a.mod"), r.mods)
        assertEquals(emptyList(), r.missing)
    }

    @Test
    fun `a DLC missing from a scanned game folder is reported`() {
        val r = GameImport.of(ids(core, royalty), ids(core).toSet(), emptyMap())
        assertEquals(emptyList(), r.mods)
        assertEquals(ids(royalty), r.missing)
    }

    @Test
    fun `duplicates collapse`() {
        val r = GameImport.of(ids("a.mod", "A.Mod"), ids("a.mod").toSet(), emptyMap())
        assertEquals(ids("a.mod"), r.mods)
    }
}
