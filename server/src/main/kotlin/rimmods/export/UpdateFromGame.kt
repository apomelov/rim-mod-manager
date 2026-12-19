package rimmods.export

import kotlinx.serialization.Serializable
import rimmods.scan.Mod
import rimmods.scan.PackageId

/**
 * Update a build from the game (requirements, Builds, Update from the game): change the selection as little
 * as possible so that the build's plan comes closer to the game's list. Pure, like [ApplyPlan].
 */
object UpdateFromGame {
    /** A "−" mod that stays: not selected, but pulled in [by] selected mods (as a dependency or a translation). */
    @Serializable
    data class Kept(val mod: PackageId, val by: List<PackageId>)

    @Serializable
    data class Plan(
        /** The diff before the update: in the game, not in the build's plan. */
        val added: List<PackageId>,
        /** The diff before the update: in the build's plan, not in the game. */
        val removed: List<PackageId>,
        /** "+" mods that get selected. */
        val select: List<PackageId>,
        /** "−" mods that get unselected. */
        val unselect: List<PackageId>,
        /** The build's selection after the update: the old order, new mods at the end. */
        val selection: List<PackageId>,
        val kept: List<Kept>,
        /** "+" mods that cannot be selected: not on disk. */
        val notOnDisk: List<PackageId>,
        /** "+" marked translations whose originals stay out of the build: translations have no checkbox. */
        val translationsLeftOut: List<PackageId>,
        /** Whether the build then has the game's mods (order aside). */
        val matchesAfter: Boolean,
    )

    fun of(
        selected: List<PackageId>,
        onDisk: Map<PackageId, Mod>,
        translations: Map<PackageId, List<PackageId>>,
        active: List<PackageId>,
    ): Plan {
        fun planned(mods: List<PackageId>) = GameStatus.wouldWrite(ApplyPlan.of(mods, onDisk, translations))

        val (added, removed) = GameStatus.diff(planned(selected), active)
        val select = added.filter { it in onDisk && it !in translations }
        val unselect = removed.filter { it in selected }
        val selection = selected.filter { it !in unselect } + select.filter { it !in selected }

        val (stillAdded, stillRemoved) = GameStatus.diff(planned(selection), active)
        val kept = stillRemoved.map { r -> Kept(r, by = selection.filter { s -> r in planned(listOf(s)) }) }
        return Plan(
            added = added,
            removed = removed,
            select = select,
            unselect = unselect,
            selection = selection,
            kept = kept,
            notOnDisk = stillAdded.filter { it !in onDisk },
            translationsLeftOut = stillAdded.filter { it in onDisk && it in translations },
            matchesAfter = stillAdded.isEmpty() && stillRemoved.isEmpty(),
        )
    }
}
