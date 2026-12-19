package rimmods.export

import kotlin.test.Test
import kotlin.test.assertEquals
import rimmods.export.GameStatus.Match
import rimmods.scan.AboutInfo
import rimmods.scan.Dependency
import rimmods.scan.Mod
import rimmods.scan.PackageId

class GameStatusTest {
    private fun id(s: String) = PackageId.of(s)
    private fun ids(vararg s: String) = s.map(PackageId::of)

    private fun mod(packageId: String, deps: List<String> = emptyList(), loadAfter: List<String> = emptyList()) = Mod(
        about = AboutInfo(
            packageId = id(packageId), packageIdOriginal = packageId, name = packageId, authors = emptyList(),
            description = "", supportedVersions = emptyList(),
            dependencies = deps.map { Dependency(id(it), displayName = it, workshopId = "1", alternatives = emptyList()) },
            loadAfter = ids(*loadAfter.toTypedArray()), loadBefore = emptyList(),
            forceLoadAfter = emptyList(), forceLoadBefore = emptyList(), incompatibleWith = emptyList(),
        ),
        workshopId = null,
        folder = "/mods/$packageId",
    )

    private val core = "ludeon.rimworld"

    // b loads after a, so the plan for {a, b} is Core, a, b.
    private val onDisk = listOf(mod("a.mod"), mod("b.mod", loadAfter = listOf("a.mod")), mod("c.mod"), mod("needs.lib", deps = listOf("gone.lib")))
        .associateBy { it.packageId }

    private fun full(builds: Map<String, List<String>>, active: List<String>, disk: Map<PackageId, Mod> = onDisk) =
        GameStatus.of(
            builds = builds.mapValues { (_, v) -> ids(*v.toTypedArray()) },
            onDisk = disk,
            translations = emptyMap(),
            active = ids(*active.toTypedArray()),
        )

    /** Only the match level of each build. */
    private fun status(builds: Map<String, List<String>>, active: List<String>) = full(builds, active).mapValues { it.value.match }

    @Test
    fun `same mods in the same order is exact`() {
        assertEquals(mapOf("B" to Match.EXACT), status(mapOf("B" to listOf("a.mod", "b.mod")), listOf(core, "a.mod", "b.mod")))
    }

    @Test
    fun `same mods in another order is same set`() {
        assertEquals(mapOf("B" to Match.SAME_SET), status(mapOf("B" to listOf("a.mod", "b.mod")), listOf(core, "b.mod", "a.mod")))
    }

    @Test
    fun `a mod more or less is close, with the diff - added in game order, removed in plan order`() {
        val builds = mapOf("B" to listOf("a.mod", "b.mod"))
        assertEquals(
            mapOf("B" to GameStatus.BuildMatch(Match.CLOSE, added = emptyList(), removed = ids("b.mod"))),
            full(builds, listOf(core, "a.mod")),
        )
        assertEquals(
            mapOf("B" to GameStatus.BuildMatch(Match.CLOSE, added = ids("x.mod", "c.mod"), removed = ids("a.mod"))),
            full(builds, listOf(core, "x.mod", "b.mod", "c.mod")),
        )
    }

    @Test
    fun `order does not count in a close diff`() {
        assertEquals(mapOf("B" to Match.CLOSE), status(mapOf("B" to listOf("a.mod", "b.mod")), listOf("b.mod", core)))
    }

    @Test
    fun `up to 5 mods apart is close, 6 is no match and is left out of the result`() {
        val five = listOf(core, "a.mod", "b.mod", "x1", "x2", "x3", "x4", "x5")
        assertEquals(mapOf("B" to Match.CLOSE), status(mapOf("B" to listOf("a.mod", "b.mod")), five))
        assertEquals(mapOf("B" to Match.CLOSE), status(mapOf("B" to listOf("a.mod", "b.mod")), listOf(core, "x1", "x2", "x3")))
        assertEquals(emptyMap(), status(mapOf("B" to listOf("a.mod", "b.mod")), five + "x6"))
        assertEquals(emptyMap(), status(mapOf("B" to listOf("a.mod", "b.mod")), listOf(core, "x1", "x2", "x3", "x4")))
    }

    @Test
    fun `game mods not on disk count in the diff`() {
        assertEquals(
            mapOf("B" to GameStatus.BuildMatch(Match.CLOSE, added = ids("gone.mod"))),
            full(mapOf("B" to listOf("a.mod")), listOf(core, "a.mod", "gone.mod")),
        )
    }

    @Test
    fun `a mod listed twice in the game counts once`() {
        assertEquals(mapOf("B" to Match.SAME_SET), status(mapOf("B" to listOf("a.mod")), listOf(core, "a.mod", "a.mod")))
    }

    @Test
    fun `the comparison uses the plan, so dependencies and translations count`() {
        val withTranslation = mapOf("a.mod.ru" to listOf("a.mod"))
        val onDiskWithTr = onDisk + (id("a.mod.ru") to mod("a.mod.ru"))
        val result = GameStatus.of(
            builds = mapOf("B" to ids("a.mod")),
            onDisk = onDiskWithTr,
            translations = withTranslation.map { (t, o) -> id(t) to ids(*o.toTypedArray()) }.toMap(),
            active = ids(core, "a.mod", "a.mod.ru"),
        )
        assertEquals(mapOf("B" to Match.EXACT), result.mapValues { it.value.match })
        // Without the translation in the game, the list Apply would write has one mod more.
        val withoutTr = GameStatus.of(
            builds = mapOf("B" to ids("a.mod")),
            onDisk = onDiskWithTr,
            translations = withTranslation.map { (t, o) -> id(t) to ids(*o.toTypedArray()) }.toMap(),
            active = ids(core, "a.mod"),
        )
        assertEquals(mapOf("B" to GameStatus.BuildMatch(Match.CLOSE, removed = ids("a.mod.ru"))), withoutTr)
    }

    @Test
    fun `several builds can match the same game list`() {
        val builds = mapOf("One" to listOf("a.mod", "b.mod"), "Copy" to listOf("b.mod", "a.mod"), "Other" to listOf("c.mod"))
        // "Other" is 3 mods apart: close.
        assertEquals(mapOf("One" to Match.EXACT, "Copy" to Match.EXACT, "Other" to Match.CLOSE), status(builds, listOf(core, "a.mod", "b.mod")))
    }

    @Test
    fun `a blocked build is compared by the list it would have, without the missing mods`() {
        assertEquals(mapOf("B" to Match.EXACT), status(mapOf("B" to listOf("needs.lib")), listOf(core, "needs.lib")))
    }

    @Test
    fun `an empty game list matches nothing, not even an empty build`() {
        assertEquals(emptyMap(), status(mapOf("Empty" to emptyList()), emptyList()))
    }

    @Test
    fun `an empty build matches a game list of Core alone`() {
        assertEquals(mapOf("Empty" to Match.EXACT), status(mapOf("Empty" to emptyList()), listOf(core)))
    }
}
