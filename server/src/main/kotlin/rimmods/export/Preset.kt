package rimmods.export

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import rimmods.scan.Mod
import rimmods.scan.PackageId

@Serializable
data class PresetEntry(val packageId: String, val name: String, val workshopId: String)

/** RimDroid's preset, contract version 1 (docs/rimdroid.md): the resolved mod list in load order, with Workshop ids. */
@Serializable
data class Preset(val version: Int, val name: String, val mods: List<PresetEntry>) {
    fun toJson(): String = json.encodeToString(serializer(), this)

    /** A preset and what the summary dialog warns about. */
    data class Result(
        val preset: Preset,
        /** Dependencies not on the PC, sent with the Workshop id their requirer names. */
        val missingSent: List<PackageId>,
        /** Dependencies not on the PC without a Workshop id: left out. */
        val missingLeftOut: List<PackageId>,
        /** Sent with `""` (not Core/DLCs): the phone cannot download them. */
        val noWorkshopId: List<PackageId>,
    )

    companion object {
        const val VERSION = 1

        @OptIn(ExperimentalSerializationApi::class)
        private val json = Json {
            prettyPrint = true
            prettyPrintIndent = "  "
            encodeDefaults = true
        }

        private val UNSAFE = Regex("[^A-Za-z0-9._-]")
        private val DIGITS = Regex("[0-9]+")

        /**
         * The file name pushed to the phone. Only `[A-Za-z0-9._-]`: it is also passed through `adb shell`,
         * which joins its arguments into one shell command line on the device.
         */
        fun fileName(name: String): String = name.trim().replace(UNSAFE, "_") + ".json"

        /** [plan]'s [ActivationPlan.presetOrder], plus missing dependencies whose Workshop id is known. */
        fun of(name: String, plan: ActivationPlan, onDisk: Map<PackageId, Mod>): Result {
            val clean = name.trim()
            require(clean.isNotEmpty()) { "Preset name is empty" }

            val order = plan.presetOrder
            val (withId, withoutId) = plan.missingDependencies.partition { it.dependency.workshopId?.matches(DIGITS) == true }
            // Each missing dependency goes right before the first mod in the list that requires it.
            val before = withId.groupBy { m -> m.requiredBy.minOf { order.indexOf(it).takeIf { i -> i >= 0 } ?: order.size } }

            fun entry(id: PackageId): PresetEntry {
                val mod = onDisk[id]
                val workshopId = if (id.isLudeon) "" else mod?.workshopId?.takeIf { it.matches(DIGITS) }.orEmpty()
                return PresetEntry(id.value, mod?.about?.name ?: id.value, workshopId)
            }

            val entries = mutableListOf<PresetEntry>()
            for (i in 0..order.size) {
                before[i].orEmpty().forEach { m ->
                    entries += PresetEntry(m.dependency.packageId.value, m.dependency.displayName ?: m.dependency.packageId.value, m.dependency.workshopId!!)
                }
                if (i < order.size) entries += entry(order[i])
            }

            return Result(
                preset = Preset(VERSION, clean, entries),
                missingSent = withId.map { it.dependency.packageId },
                missingLeftOut = withoutId.map { it.dependency.packageId },
                noWorkshopId = entries.filter { it.workshopId.isEmpty() }.map { PackageId.of(it.packageId) }.filterNot { it.isLudeon },
            )
        }
    }
}
