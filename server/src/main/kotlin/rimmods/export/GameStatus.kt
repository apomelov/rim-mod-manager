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

        /** Up to [MAX_DIFF] mods apart, see [BuildMatch.added] and [BuildMatch.removed]. */
        @SerialName("close") CLOSE,
    }

    /** [added]: in the game, not in the build's plan (game order); [removed]: in the plan, not in the game (plan order). */
    @Serializable
    data class BuildMatch(val match: Match, val added: List<PackageId> = emptyList(), val removed: List<PackageId> = emptyList())

    /** The most mods apart (added and removed together) that still count as a close match. */
    const val MAX_DIFF = 5

    /** Builds that match [active], by name; builds further apart than [MAX_DIFF] are left out. */
    fun of(
        builds: Map<String, List<PackageId>>,
        onDisk: Map<PackageId, Mod>,
        translations: Map<PackageId, List<PackageId>>,
        active: List<PackageId>,
    ): Map<String, BuildMatch> {
        if (active.isEmpty()) return emptyMap()
        return builds.mapNotNull { (name, selected) ->
            compare(ApplyPlan.of(selected, onDisk, translations), active)?.let { name to it }
        }.toMap()
    }

    /** How the list [plan] would write compares with [active]; null when more than [MAX_DIFF] mods apart. */
    fun compare(plan: ApplyPlan, active: List<PackageId>): BuildMatch? {
        val list = wouldWrite(plan)
        if (list == active) return BuildMatch(Match.EXACT)
        val (added, removed) = diff(list, active)
        return when {
            added.isEmpty() && removed.isEmpty() -> BuildMatch(Match.SAME_SET)
            added.size + removed.size <= MAX_DIFF -> BuildMatch(Match.CLOSE, added, removed)
            else -> null
        }
    }

    /** Mods in [active] but not in [list] (game order), and in [list] but not in [active] (list order); order ignored. */
    fun diff(list: List<PackageId>, active: List<PackageId>): Pair<List<PackageId>, List<PackageId>> {
        val listSet = list.toSet()
        val activeSet = active.toSet()
        return active.distinct().filter { it !in listSet } to list.filter { it !in activeSet }
    }

    /** What Apply writes; for a blocked build, the list it would have without the missing mods (the game list may come from elsewhere). */
    fun wouldWrite(plan: ApplyPlan): List<PackageId> = if (plan.blocked) plan.presetOrder else plan.order
}
