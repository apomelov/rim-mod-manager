package rimmods.export

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import rimmods.scan.AboutInfo
import rimmods.scan.Dependency
import rimmods.scan.Mod
import rimmods.scan.PackageId

class UpdateFromGameTest {
    private fun id(s: String) = PackageId.of(s)
    private fun ids(vararg s: String) = s.map(PackageId::of)

    private fun mod(packageId: String, deps: List<String> = emptyList()) = Mod(
        about = AboutInfo(
            packageId = id(packageId), packageIdOriginal = packageId, name = packageId, authors = emptyList(),
            description = "", supportedVersions = emptyList(),
            dependencies = deps.map { Dependency(id(it), displayName = it, workshopId = "1", alternatives = emptyList()) },
            loadAfter = emptyList(), loadBefore = emptyList(),
            forceLoadAfter = emptyList(), forceLoadBefore = emptyList(), incompatibleWith = emptyList(),
        ),
        workshopId = null,
        folder = "/mods/$packageId",
    )

    private val core = "ludeon.rimworld"
    private val onDisk = listOf(
        mod("a.mod"), mod("b.mod"), mod("c.mod"), mod("d.mod"),
        mod("uses.lib", deps = listOf("the.lib")), mod("the.lib"),
        mod("a.mod.ru"), mod("e.mod.ru"), mod("e.mod"),
    ).associateBy { it.packageId }
    private val marks = mapOf(id("a.mod.ru") to ids("a.mod"), id("e.mod.ru") to ids("e.mod"))

    private fun update(selected: List<String>, game: List<String>): UpdateFromGame.Plan =
        UpdateFromGame.of(ids(*selected.toTypedArray()), onDisk, marks, ids(*game.toTypedArray()))

    @Test
    fun `plus mods get selected, selected minus mods unselected, the order of the selection kept`() {
        val p = update(listOf("c.mod", "a.mod", "b.mod"), listOf(core, "a.mod", "a.mod.ru", "c.mod", "d.mod"))
        assertEquals(ids("d.mod"), p.select)
        assertEquals(ids("b.mod"), p.unselect)
        assertEquals(ids("c.mod", "a.mod", "d.mod"), p.selection)
        assertTrue(p.matchesAfter)
    }

    @Test
    fun `a minus dependency stays, with the mod that pulls it in`() {
        val p = update(listOf("uses.lib"), listOf(core, "uses.lib"))
        assertEquals(emptyList(), p.unselect)
        assertEquals(listOf(UpdateFromGame.Kept(id("the.lib"), by = ids("uses.lib"))), p.kept)
        assertEquals(false, p.matchesAfter)
    }

    @Test
    fun `a minus translation stays, pulled in by its original`() {
        val p = update(listOf("a.mod"), listOf(core, "a.mod"))
        assertEquals(listOf(UpdateFromGame.Kept(id("a.mod.ru"), by = ids("a.mod"))), p.kept)
    }

    @Test
    fun `a minus dependency goes away with the selected mod that pulled it in`() {
        val p = update(listOf("uses.lib", "b.mod"), listOf(core, "b.mod"))
        assertEquals(ids("uses.lib"), p.unselect)
        assertEquals(emptyList(), p.kept)
        assertTrue(p.matchesAfter)
    }

    @Test
    fun `a plus mod not on disk is not selected and is reported`() {
        val p = update(listOf("b.mod"), listOf(core, "b.mod", "gone.mod"))
        assertEquals(emptyList(), p.select)
        assertEquals(ids("gone.mod"), p.notOnDisk)
        assertEquals(false, p.matchesAfter)
    }

    @Test
    fun `a plus marked translation comes with its original, or is reported when the original stays out`() {
        val withOriginal = update(listOf("b.mod"), listOf(core, "b.mod", "e.mod", "e.mod.ru"))
        assertEquals(ids("e.mod"), withOriginal.select)
        assertEquals(emptyList(), withOriginal.translationsLeftOut)
        assertTrue(withOriginal.matchesAfter)

        val alone = update(listOf("b.mod"), listOf(core, "b.mod", "e.mod.ru"))
        assertEquals(emptyList(), alone.select)
        assertEquals(ids("e.mod.ru"), alone.translationsLeftOut)
    }

    @Test
    fun `the diff shown is the one before the update`() {
        val p = update(listOf("a.mod", "b.mod"), listOf(core, "a.mod", "a.mod.ru", "d.mod"))
        assertEquals(ids("d.mod"), p.added)
        assertEquals(ids("b.mod"), p.removed)
    }
}
