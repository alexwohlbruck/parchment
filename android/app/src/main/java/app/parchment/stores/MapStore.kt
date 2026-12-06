package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.imagery.DEFAULT_IMAGERY_STACK
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** The map settings, stored under the web's `map-settings` names and defaults. */
@Serializable
data class MapSettings(
    val projection: String = MapProjection.Globe.id,
    val basemap: String = Basemap.Standard.id,
    val mapStyle: String = "charlotte",
    val poiStyle: String = "badge",
    val hdRoads: Boolean? = null,
    val poiLabels: Boolean = true,
    val roadLabels: Boolean = true,
    val transitLabels: Boolean = true,
    val placeLabels: Boolean = true,
    val indoorMaps: Boolean = true,
    val terrain3d: Boolean = true,
    val buildings3d: Boolean = true,
    val objects3d: Boolean = true,
    val satelliteImagery: List<String> = DEFAULT_IMAGERY_STACK,
    val shadows: String = ShadowMode.DEFAULT.id,
) {
    val shadowMode get() = ShadowMode.from(shadows)

    val hdRoadsOn get() = hdRoads ?: true

    fun variant(dark: Boolean, basemap: Basemap = Basemap.Standard) =
        MapStyleVariant(mapStyle, dark, poiStyle, hdRoads = hdRoadsOn, basemap = basemap)

    val mapProjection get() = MapProjection.entries.find { it.id == projection } ?: MapProjection.Mercator

    val storedBasemap get() = Basemap.from(basemap)

    val labels get() = LabelSettings(poiLabels, roadLabels, transitLabels, placeLabels)

    /** Raised ground with flat buildings reads as a bug, so terrain brings the skyline with it. */
    fun withTerrain3d(on: Boolean) = copy(terrain3d = on, buildings3d = buildings3d || on)

    /** Flat buildings on raised ground read as a bug, so dropping them drops the terrain too. */
    fun withBuildings3d(on: Boolean) = copy(buildings3d = on, terrain3d = terrain3d && on)
}

class MapStore(storage: PreferenceStorage) {
    private val stored = storage.json(SETTINGS, MapSettings())

    val settings: StateFlow<MapSettings> = stored.flow

    fun update(change: (MapSettings) -> MapSettings) {
        stored.value = change(stored.value)
    }

    fun setBasemap(basemap: Basemap) = update { it.copy(basemap = basemap.id) }

    fun setMapStyle(id: String) = update { it.copy(mapStyle = id) }

    fun setPoiStyle(id: String) = update { it.copy(poiStyle = id) }

    fun setTerrain3d(on: Boolean) = update { it.withTerrain3d(on) }

    fun setBuildings3d(on: Boolean) = update { it.withBuildings3d(on) }

    fun setShadowMode(mode: ShadowMode) = update { it.copy(shadows = mode.id) }

    /** The layers sheet's Labels row: road and place labels together, transit labels untouched. */
    fun setLabels(on: Boolean) = update { it.copy(roadLabels = on, placeLabels = on) }

    private companion object {
        val SETTINGS = stringPreferencesKey("map-settings")
    }
}
