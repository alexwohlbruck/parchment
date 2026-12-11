package app.parchment.lib.quickedit

import app.parchment.types.PresetSummary
import app.parchment.types.TagChange
import java.time.LocalDate

/** `preset-tags.ts`, `lifecycle.ts` and `tag-diff.ts`: how a feature's tags change with its type, when it closes, and what changed. */
object TagEdits {
    /**
     * Swaps a feature from one preset to another: the old type's tags and any chain go, the new type's come in, and
     * everything else stays. Wildcard values describe a match, so they're never written or removed.
     */
    fun retag(tags: Map<String, String>, from: PresetSummary?, to: PresetSummary): Map<String, String> {
        val next = tags.toMutableMap()
        if (from != null && from.id != to.id) {
            next.keys.removeAll { it == "brand" || it.startsWith("brand:") }
            for ((key, value) in presetTags(from)) if (value != "*" && next[key] == value) next.remove(key)
        }
        for ((key, value) in presetTags(to)) if (value != "*") next[key] = value
        return next
    }

    private fun presetTags(preset: PresetSummary) = preset.tags + preset.addTags.orEmpty()

    private val businessKeys = listOf("amenity", "shop", "office", "craft", "leisure", "tourism", "healthcare", "club")
    private val keptKeys = setOf("building", "level", "height", "min_height", "layer", "area", "indoor", "entrance", "note", "fixme")
    private val keptPrefixes = listOf("addr:", "building:", "roof:", "level:")

    /** Whether the feature is something that can close, rather than a building or a bench. */
    fun isBusiness(tags: Map<String, String>) = businessKeys.any { !tags[it].isNullOrEmpty() }

    /** OSM's lifecycle convention for a business that has closed: its type moves under `disused:`, the premises stay. */
    fun markClosed(tags: Map<String, String>, checkDate: String): Map<String, String> {
        val next = mutableMapOf<String, String>()
        for ((key, value) in tags) {
            when {
                key in businessKeys -> next["disused:$key"] = value
                key in keptKeys || keptPrefixes.any { key.startsWith(it) } || key.startsWith("disused:") -> next[key] = value
            }
        }
        val oldNames = listOfNotNull(tags["old_name"], tags["name"]).filter { it.isNotEmpty() }.distinct()
        if (oldNames.isNotEmpty()) next["old_name"] = oldNames.joinToString(";")
        next["check_date"] = checkDate
        return next
    }

    /** Today as `YYYY-MM-DD` in the device's zone, the web's `sv-SE` date. */
    fun today(): String = LocalDate.now().toString()

    fun diff(from: Map<String, String>, to: Map<String, String>): List<TagChange> =
        (from.keys + to.keys).sorted().filter { from[it] != to[it] }.map { TagChange(it, from[it], to[it]) }
}
