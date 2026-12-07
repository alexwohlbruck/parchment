package app.parchment.lib.preferences

import app.parchment.types.SelectedMode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

// The routing defaults and speech preferences from the web's lib/preferences/navigation-preferences.ts. Keys left undefined there are left out here.

val ROUTING_MODES = listOf(SelectedMode.WALKING, SelectedMode.BIKING, SelectedMode.TRANSIT, SelectedMode.DRIVING)

/** Keys shared by every mode; everything else is stored per mode. */
private val GENERAL_KEYS = setOf("ferries", "routingEngine", "useKnownVehicleLocations", "useKnownParkingLocations", "customModelOverride")

data class RoutingPreferenceSlices(val general: JsonObject, val mode: Map<String, JsonObject>)

private fun obj(vararg pairs: Pair<String, Any>) = JsonObject(
    pairs.associate { (key, value) ->
        key to when (value) {
            is Boolean -> JsonPrimitive(value)
            is Number -> JsonPrimitive(value)
            else -> JsonPrimitive(value.toString())
        }
    },
)

fun defaultRoutingPreferences() = RoutingPreferenceSlices(
    general = obj("ferries" to 0.5, "useKnownVehicleLocations" to true, "useKnownParkingLocations" to true),
    mode = mapOf(
        SelectedMode.WALKING to obj("hills" to 0.5, "litPaths" to 0),
        SelectedMode.BIKING to obj("hills" to 0.5, "surfaceQuality" to 0.25, "safetyVsSpeed" to 0.5),
        SelectedMode.DRIVING to obj("highways" to 0.5, "tolls" to 0.5, "preferHOV" to false, "shortest" to false),
        SelectedMode.TRANSIT to obj("maxWalkingDistance" to 1000, "maxTransfers" to 3, "transitBufferMinutes" to 2, "wheelchairAccessible" to false),
    ),
)

/** Stored preferences over the defaults; a legacy flat blob applies its per-mode keys to every mode. */
fun parseRoutingPreferences(stored: JsonElement?): RoutingPreferenceSlices {
    val defaults = defaultRoutingPreferences()
    val root = stored as? JsonObject ?: return defaults
    val general = root["general"] as? JsonObject
    val modes = root["mode"] as? JsonObject
    if (general != null && modes != null) {
        return RoutingPreferenceSlices(
            JsonObject(defaults.general + general),
            defaults.mode.mapValues { (mode, slice) -> JsonObject(slice + ((modes[mode] as? JsonObject) ?: emptyMap())) },
        )
    }
    val (shared, perMode) = root.entries.partition { it.key in GENERAL_KEYS }
    return RoutingPreferenceSlices(
        JsonObject(defaults.general + shared.associate { it.toPair() }),
        defaults.mode.mapValues { (_, slice) -> JsonObject(slice + perMode.associate { it.toPair() }) },
    )
}

/** The request's preferences: general under the selected mode's slice. All modes send cycling's (a server limitation). */
fun RoutingPreferenceSlices.forMode(selectedMode: String): JsonObject {
    val key = if (selectedMode == SelectedMode.MULTI) SelectedMode.BIKING else selectedMode
    return JsonObject(general + mode[key].orEmpty())
}

/** Each estimable mode's preferences, merged over the general ones (`useEstimatePreferences`). */
fun RoutingPreferenceSlices.forEstimates(modes: List<String>): JsonObject = JsonObject(modes.associateWith { forMode(it) })

data class SpeechPreferences(
    val rate: Double = 1.0,
    /** Voice id per locale; absent or empty picks automatically. */
    val voices: Map<String, String> = emptyMap(),
) {
    fun voice(locale: String): String? = voices[locale]?.takeIf { it.isNotEmpty() }

    fun toJson(): JsonObject = JsonObject(
        mapOf("rate" to JsonPrimitive(rate), "voices" to JsonObject(voices.mapValues { JsonPrimitive(it.value) })),
    )

    companion object {
        /** `mergeSpeechPreferences`: stored values over the defaults. */
        fun merge(stored: JsonElement?): SpeechPreferences {
            val root = stored as? JsonObject ?: return SpeechPreferences()
            val defaults = SpeechPreferences()
            return SpeechPreferences(
                rate = (root["rate"] as? JsonPrimitive)?.takeUnless { it.isString }?.doubleOrNull ?: defaults.rate,
                voices = (root["voices"] as? JsonObject)
                    ?.mapNotNull { (locale, voice) -> (voice as? JsonPrimitive)?.takeIf { it.isString }?.let { locale to it.content } }
                    ?.toMap() ?: defaults.voices,
            )
        }
    }
}
