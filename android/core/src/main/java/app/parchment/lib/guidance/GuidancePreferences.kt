package app.parchment.lib.guidance

import app.parchment.lib.directions.canonicalMode
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

// The web's lib/guidance/guidance-preferences.ts and its `mergeGuidancePreferences`. Sound is keyed by canonical mode.

enum class SoundMode(val id: String) {
    All("all"), Alerts("alerts"), Silent("silent");

    /** The mode the sound button moves to next. */
    val next: SoundMode get() = entries[(ordinal + 1) % entries.size]

    companion object {
        fun of(id: String): SoundMode? = entries.firstOrNull { it.id == id }
    }
}

enum class SpeedDisplay(val id: String) {
    Both("both"), Limit("limit"), Speedometer("speedometer"), None("none");

    companion object {
        fun of(id: String): SpeedDisplay? = entries.firstOrNull { it.id == id }
    }
}

data class GuidancePreferences(
    val cameraMode: CameraMode = CameraMode.Follow3d,
    val bearingMode: BearingMode = BearingMode.LookAhead,
    /** Per canonical travel mode: walkers mostly want quiet, drivers want every turn. */
    val sound: Map<String, SoundMode> = DEFAULT_SOUND,
    val autoSwitchDocks: Boolean = true,
    val speedDisplay: SpeedDisplay = SpeedDisplay.Both,
    val adaptiveSpeech: Boolean = true,
    /** A paired watch taps the wrist before turns (31c). */
    val watchHaptics: Boolean = true,
    /** The position marker per puck mode (`vehicle-indicator.ts`), as stored; read through [vehicleChoice]. */
    val vehicle: JsonObject? = null,
    /** Stored keys this app doesn't read, kept so saving doesn't drop them. */
    val unread: Map<String, JsonElement> = emptyMap(),
) {
    fun soundMode(travelMode: String): SoundMode = sound[canonicalMode(travelMode)] ?: SoundMode.All

    fun withSoundMode(travelMode: String, mode: SoundMode) = copy(sound = sound + (canonicalMode(travelMode) to mode))

    fun cycleSoundMode(travelMode: String) = withSoundMode(travelMode, soundMode(travelMode).next)

    fun toJson(): JsonObject = JsonObject(
        unread + mapOf(
            "cameraMode" to JsonPrimitive(cameraMode.id),
            "bearingMode" to JsonPrimitive(bearingMode.id),
            "sound" to JsonObject(sound.mapValues { JsonPrimitive(it.value.id) }),
            "autoSwitchDocks" to JsonPrimitive(autoSwitchDocks),
            "speedDisplay" to JsonPrimitive(speedDisplay.id),
            "adaptiveSpeech" to JsonPrimitive(adaptiveSpeech),
            "watchHaptics" to JsonPrimitive(watchHaptics),
        ) + listOfNotNull(vehicle?.let { "vehicle" to it }),
    )

    companion object {
        val DEFAULT_SOUND = mapOf("driving" to SoundMode.All, "cycling" to SoundMode.All, "walking" to SoundMode.Alerts)
        private val KNOWN = setOf("cameraMode", "bearingMode", "sound", "autoSwitchDocks", "speedDisplay", "adaptiveSpeech", "watchHaptics", "vehicle")

        /** Stored preferences over the defaults, key by key, so keys added since the account last saved take their default. */
        fun merge(stored: JsonElement?): GuidancePreferences {
            val root = stored as? JsonObject ?: return GuidancePreferences()
            val defaults = GuidancePreferences()
            fun string(key: String) = (root[key] as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            fun bool(key: String) = (root[key] as? JsonPrimitive)?.booleanOrNull
            return GuidancePreferences(
                cameraMode = string("cameraMode")?.let(CameraMode::of) ?: defaults.cameraMode,
                bearingMode = string("bearingMode")?.let { id -> BearingMode.entries.firstOrNull { it.id == id } } ?: defaults.bearingMode,
                sound = (root["sound"] as? JsonObject)?.let(::canonicalSound) ?: defaults.sound,
                autoSwitchDocks = bool("autoSwitchDocks") ?: defaults.autoSwitchDocks,
                speedDisplay = string("speedDisplay")?.let(SpeedDisplay::of) ?: defaults.speedDisplay,
                adaptiveSpeech = bool("adaptiveSpeech") ?: defaults.adaptiveSpeech,
                watchHaptics = bool("watchHaptics") ?: defaults.watchHaptics,
                vehicle = root["vehicle"] as? JsonObject,
                unread = root.filterKeys { it !in KNOWN },
            )
        }

        /** A `cycling` entry wins over one the web stored under the planner's `biking`. */
        private fun canonicalSound(stored: JsonObject): Map<String, SoundMode> =
            stored.entries.sortedByDescending { it.key == "biking" }.mapNotNull { (mode, value) ->
                (value as? JsonPrimitive)?.contentOrNull?.let(SoundMode::of)?.let { canonicalMode(mode) to it }
            }.toMap()
    }
}
