package rimmods.library

import rimmods.scan.PackageId

/**
 * A new build from the game's current mod list (`ModsConfig.xml`). Every active mod is selected, dependencies included:
 * the user knows the list by its size, and a minimal set that activation would expand again looks like lost mods.
 * Left out: Core (always written) and marked translations (no checkbox; added at activation).
 */
data class GameImport(
    /** Selected in the new build, in the game's order. */
    val mods: List<PackageId>,
    /** Marked translations left out. */
    val translations: List<PackageId>,
    /** Active in the game but not on disk: left out and reported. */
    val missing: List<PackageId>,
) {
    companion object {
        private val CORE = PackageId.CORE_AND_DLCS.first()

        /** [onDisk]: every mod found, Core/DLCs included; if Core is absent the game folder was not scanned and every Core/DLC id counts as installed. */
        fun of(active: List<PackageId>, onDisk: Set<PackageId>, translations: Map<PackageId, List<PackageId>>): GameImport {
            val gameScanned = CORE in onDisk
            val mods = mutableListOf<PackageId>()
            val trans = mutableListOf<PackageId>()
            val missing = mutableListOf<PackageId>()
            for (id in active.distinct()) {
                when {
                    id == CORE -> {}
                    id !in onDisk && !(id.isLudeon && !gameScanned) -> missing += id
                    id in translations -> trans += id
                    else -> mods += id
                }
            }
            return GameImport(mods, trans, missing)
        }
    }
}
