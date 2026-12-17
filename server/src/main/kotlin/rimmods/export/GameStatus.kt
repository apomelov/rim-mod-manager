package rimmods.export

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import rimmods.scan.Mod
import rimmods.scan.PackageId

/**
 * Which builds are in the game (requirements, Builds, Game status): a dry run of Apply for every build,
 * compared with the game's active mods. Pure: the caller supplies the scan, the marks and the game list.
 */
object GameStatus {
    @Serializable
    enum class Match {
        /** Same mods in the same order: applying would change nothing. */
        @SerialName("exact") EXACT,

        /** Same mods in another order: applying would only reorder them. */
        @SerialName("sameSet") SAME_SET,
    }

    /** Builds that match [active], by name; builds that do not match are left out. */
    fun of(
        builds: Map<String, List<PackageId>>,
        onDisk: Map<PackageId, Mod>,
        translations: Map<PackageId, List<PackageId>>,
        active: List<PackageId>,
    ): Map<String, Match> {
        if (active.isEmpty()) return emptyMap()
        val activeSet = active.toSet()
        return builds.mapNotNull { (name, selected) ->
            val list = wouldWrite(ApplyPlan.of(selected, onDisk, translations))
            when {
                list == active -> name to Match.EXACT
                list.toSet() == activeSet -> name to Match.SAME_SET
                else -> null
            }
        }.toMap()
    }

    /** What Apply writes; for a blocked build, the list it would have without the missing mods (the game list may come from elsewhere). */
    private fun wouldWrite(plan: ApplyPlan): List<PackageId> = if (plan.blocked) plan.presetOrder else plan.order
}
