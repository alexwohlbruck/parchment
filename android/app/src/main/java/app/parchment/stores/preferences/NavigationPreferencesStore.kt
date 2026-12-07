package app.parchment.stores.preferences

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.directions.TRIP_SORTS
import app.parchment.lib.guidance.GuidancePreferences
import app.parchment.lib.preferences.RoutingPreferenceSlices
import app.parchment.lib.preferences.SpeechPreferences
import app.parchment.lib.preferences.parseRoutingPreferences
import app.parchment.stores.PreferenceStorage
import app.parchment.types.SelectedMode
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

private val EXCLUDED_MODES = stringPreferencesKey("excluded-modes")
private val TRIP_SORT_PREFERENCE = stringPreferencesKey("trip-sort-preference")
private val ROUTING_PREFERENCES = stringPreferencesKey("routingPreferences")
private val ROUTING_PREFERENCES_TAB = stringPreferencesKey("routingPreferencesTab")
private val SPEECH_PREFERENCES = stringPreferencesKey("speech-preferences")
private val GUIDANCE_PREFERENCES = stringPreferencesKey("guidance-preferences")

fun RoutingPreferenceSlices.toJson(): JsonObject = JsonObject(mapOf("general" to general, "mode" to JsonObject(mode)))

/**
 * Trip planning and guidance preferences, on the device (the web's `navigation-preferences.store`). The shape
 * `{ excludedModes, sortPreference, routing, speech, guidance }` is what 11b will sync as `navigation`.
 */
class NavigationPreferencesStore(storage: PreferenceStorage) {
    private val storedExcluded = storage.json(EXCLUDED_MODES, emptyList<String>())
    private val storedSort = storage.persisted(TRIP_SORT_PREFERENCE, { it?.trim('"')?.takeIf { sort -> sort in TRIP_SORTS } }, { it?.let { "\"$it\"" } ?: "null" })
    private val storedRouting = storage.persisted(ROUTING_PREFERENCES, { parseRoutingPreferences(it?.let(::parseJson)) }, { it.toJson().toString() })
    private val storedTab = storage.persisted(ROUTING_PREFERENCES_TAB, { it?.takeIf { tab -> tab in ROUTING_TABS } ?: SelectedMode.WALKING }, { it })
    private val storedSpeech = storage.persisted(SPEECH_PREFERENCES, { SpeechPreferences.merge(it?.let(::parseJson)) }, { it.toJson().toString() })
    private val storedGuidance = storage.persisted(GUIDANCE_PREFERENCES, { GuidancePreferences.merge(it?.let(::parseJson)) }, { it.toJson().toString() })

    val excludedModes: StateFlow<List<String>> = storedExcluded.flow
    val sortPreference: StateFlow<String?> = storedSort.flow
    val routing: StateFlow<RoutingPreferenceSlices> = storedRouting.flow
    val routingTab: StateFlow<String> = storedTab.flow
    val speech: StateFlow<SpeechPreferences> = storedSpeech.flow
    val guidance: StateFlow<GuidancePreferences> = storedGuidance.flow

    fun isModeEnabled(token: String) = token !in storedExcluded.value

    fun setModeEnabled(token: String, enabled: Boolean) {
        val rest = storedExcluded.value - token
        storedExcluded.value = if (enabled) rest else rest + token
    }

    /** Null is the planner's own balanced order. */
    fun setSortPreference(sort: String?) {
        storedSort.value = sort
    }

    fun setGeneral(key: String, value: JsonElement) {
        val routing = storedRouting.value
        storedRouting.value = routing.copy(general = JsonObject(routing.general + (key to value)))
    }

    fun setModePreference(mode: String, key: String, value: JsonElement) {
        val routing = storedRouting.value
        val slice = routing.mode[mode] ?: JsonObject(emptyMap())
        storedRouting.value = routing.copy(mode = routing.mode + (mode to JsonObject(slice + (key to value))))
    }

    fun removeGeneral(key: String) {
        val routing = storedRouting.value
        storedRouting.value = routing.copy(general = JsonObject(routing.general - key))
    }

    fun setRoutingTab(tab: String) {
        storedTab.value = tab
    }

    fun updateSpeech(transform: (SpeechPreferences) -> SpeechPreferences) {
        storedSpeech.value = transform(storedSpeech.value)
    }

    fun updateGuidance(transform: (GuidancePreferences) -> GuidancePreferences) {
        storedGuidance.value = transform(storedGuidance.value)
    }

    private companion object {
        val ROUTING_TABS = setOf(SelectedMode.WALKING, SelectedMode.BIKING, SelectedMode.TRANSIT, SelectedMode.DRIVING)

        fun parseJson(text: String): JsonElement? = runCatching { kotlinx.serialization.json.Json.parseToJsonElement(text) }.getOrNull()
    }
}
