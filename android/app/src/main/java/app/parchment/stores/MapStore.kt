package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The map settings the basemap reads, stored under the web's `map-settings` names and defaults. */
@Serializable
data class MapSettings(
    val projection: String = MapProjection.Globe.id,
    val mapStyle: String = "charlotte",
    val poiStyle: String = "badge",
    val hdRoads: Boolean? = null,
    val poiLabels: Boolean = true,
    val roadLabels: Boolean = true,
    val transitLabels: Boolean = true,
    val placeLabels: Boolean = true,
    val indoorMaps: Boolean = true,
    val terrain3d: Boolean = true,
    val objects3d: Boolean = true,
) {
    fun variant(dark: Boolean) = MapStyleVariant(mapStyle, dark, poiStyle, hdRoads = hdRoads ?: true)

    val mapProjection get() = MapProjection.entries.find { it.id == projection } ?: MapProjection.Mercator

    val labels get() = LabelSettings(poiLabels, roadLabels, transitLabels, placeLabels)
}

class MapStore(storage: PreferenceStorage) {
    val settings: StateFlow<MapSettings> = storage.state(SETTINGS) { stored ->
        stored?.let { runCatching { json.decodeFromString<MapSettings>(it) }.getOrNull() } ?: MapSettings()
    }

    private companion object {
        val SETTINGS = stringPreferencesKey("map-settings")
        val json = Json { ignoreUnknownKeys = true }
    }
}
