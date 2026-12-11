package app.parchment.lib.preferences

import app.parchment.types.SelectedMode
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

// The routing defaults and speech preferences from the web's lib/preferences/navigation-preferences.ts. Keys left undefined there are left out here.

val ROUTING_MODES = listOf(SelectedMode.WALKING, SelectedMode.BIKING, SelectedMode.TRANSIT, SelectedMode.DRIVING)

/** Keys shared by every mode; everything else is stored per mode. */
val GENERAL_KEYS = setOf("ferries", "routingEngine", "useKnownVehicleLocations", "useKnownParkingLocations", "customModelOverride")

/** Modes a rider can rule out of trip planning, in the order they are stored. Walking is always allowed. */
val TRIP_MODE_TOKENS = listOf("transit", "biking", "bikeshare", "rideshare", "driving")

const val DEFAULT_TRANSIT_BUFFER_MINUTES = 2
const val DEFAULT_WALKING_SPEED_KPH = 5.1

/** A jog, relative to the rider's own walking pace. */
const val RUN_PACE_FACTOR = 1.8

data class RoutingPreferenceSlices(val general: JsonObject, val mode: Map<String, JsonObject>) {
    /** The general preferences under one mode's slice, as that mode's controls read them. */
    fun merged(modeKey: String): JsonObject = JsonObject(general + mode[modeKey].orEmpty())

    /** Writes [key] to the general slice when it is shared, else to [modeKey]'s (`updatePreference`). */
    fun with(modeKey: String, key: String, value: JsonElement): RoutingPreferenceSlices =
        if (key in GENERAL_KEYS) withGeneral(key, value) else withMode(modeKey, key, value)

    fun withGeneral(key: String, value: JsonElement) = copy(general = JsonObject(general + (key to value)))

    fun withMode(modeKey: String, key: String, value: JsonElement) =
        copy(mode = mode + (modeKey to JsonObject(mode[modeKey].orEmpty() + (key to value))))

    val transitBufferMinutes: Int
        get() = (mode[SelectedMode.TRANSIT]?.get("transitBufferMinutes") as? JsonPrimitive)?.doubleOrNull?.toInt() ?: DEFAULT_TRANSIT_BUFFER_MINUTES

    fun toJson(): JsonObject = JsonObject(mapOf("general" to general, "mode" to JsonObject(mode)))
}

private fun JsonObject?.flag(key: String) = (this?.get(key) as? JsonPrimitive)?.booleanOrNull == true

/** How much faster than walking the rider can run, or null when we shouldn't ask them to. */
fun runPaceFactor(routing: RoutingPreferenceSlices): Double? {
    val walking = routing.mode[SelectedMode.WALKING]
    val transit = routing.mode[SelectedMode.TRANSIT]
    if (walking.flag("wheelchairAccessible") || transit.flag("wheelchairAccessible")) return null
    val speed = (walking?.get("walkingSpeed") as? JsonPrimitive)?.doubleOrNull ?: DEFAULT_WALKING_SPEED_KPH
    return if (speed < DEFAULT_WALKING_SPEED_KPH) null else RUN_PACE_FACTOR
}

/** The excluded list with [token] switched on or off, kept in [TRIP_MODE_TOKENS] order. */
fun withModeEnabled(excluded: List<String>, token: String, enabled: Boolean): List<String> =
    TRIP_MODE_TOKENS.filter { if (it == token) !enabled else it in excluded }

/** The planning half of the account's `navigation` section: `{ excludedModes, sortPreference, routing }`. */
data class NavigationPreferences(
    val excludedModes: List<String> = emptyList(),
    /** Null ranks trips in the server's balanced order. */
    val sortPreference: String? = null,
    val routing: RoutingPreferenceSlices = defaultRoutingPreferences(),
) {
    fun isModeEnabled(token: String) = token !in excludedModes

    fun toJson(): JsonObject = JsonObject(
        mapOf(
            "excludedModes" to JsonArray(excludedModes.map(::JsonPrimitive)),
            "sortPreference" to (sortPreference?.let(::JsonPrimitive) ?: JsonNull),
            "routing" to routing.toJson(),
        ),
    )

    companion object {
        /** The stored or synced section over the defaults; a key absent keeps [base]'s value. */
        fun parse(stored: JsonElement?, base: NavigationPreferences = NavigationPreferences()): NavigationPreferences {
            val root = stored as? JsonObject ?: return base
            val sort = root["sortPreference"]
            return NavigationPreferences(
                excludedModes = (root["excludedModes"] as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content } ?: base.excludedModes,
                sortPreference = when {
                    sort == null -> base.sortPreference
                    sort is JsonPrimitive && sort.isString -> sort.content
                    else -> null
                },
                routing = root["routing"]?.let(::parseRoutingPreferences) ?: base.routing,
            )
        }
    }
}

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
