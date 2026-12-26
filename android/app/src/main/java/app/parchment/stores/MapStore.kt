package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.geo.GridSnapMode
import app.parchment.lib.imagery.DEFAULT_IMAGERY_STACK
import app.parchment.lib.map.CompassVisibility
import app.parchment.lib.map.ZoomVisibility
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.map.PointerGestures
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.MapEngineId
import app.parchment.lib.map.camera.LocateFlySpeed
import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject

/** The map settings, stored under the web's `map-settings` names and defaults. */
@Serializable
data class MapSettings(
    /** The map engine chosen, for this device only: it depends on what the device can draw. */
    val engine: String = MapEngineId.MapLibre.id,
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
    /** The 3D objects' plants turn with the year. */
    val seasons: Boolean = true,
    val satelliteImagery: List<String> = DEFAULT_IMAGERY_STACK,
    val shadows: String = ShadowMode.DEFAULT.id,
    val northUpSnap: Boolean = true,
    val gridSnapMode: String = GridSnapMode.NorthUp.id,
    val startupLocation: String = StartupLocation.LastVisited.id,
    val locateFlySpeed: String = LocateFlySpeed.Normal.id,
    /** Null until the user picks one, so this device's default never syncs. */
    val compass: String? = null,
    /** `controlSettings.streetView`; null until the user picks one, so the device's default holds. */
    val streetView: String? = null,
    /** `controlSettings.zoom`; null until the user picks one, so the layout's default holds. */
    val zoom: String? = null,
    /** `controlSettings.weather`: `always` or `never`. Kept on the device, as on the web. */
    val weather: String = "always",
    /** What a trackpad's two-finger scroll does. */
    val pointerGestures: String = PointerGestures.Natural.id,
    /** The device-only setting [pointerGestures] replaced, read once by [migrated]. */
    @SerialName("trackpadScroll") val legacyTrackpadScroll: String? = null,
) {
    val mapEngine get() = MapEngineId.from(engine)

    val pointerGesture get() = PointerGestures.from(pointerGestures)

    /** Carries a setting chosen before it synced into [pointerGestures]. */
    fun migrated() = legacyTrackpadScroll?.let {
        copy(pointerGestures = PointerGestures.fromTrackpadScroll(it).id, legacyTrackpadScroll = null)
    } ?: this

    val weatherShown get() = weather != "never"

    val compassVisibility get() = CompassVisibility.from(compass)

    fun zoomVisibility(wide: Boolean) = ZoomVisibility.from(zoom, wide)

    val shadowMode get() = ShadowMode.from(shadows)

    val gridSnap get() = GridSnapMode.from(gridSnapMode)

    val locateSpeed get() = LocateFlySpeed.from(locateFlySpeed)

    /** A synced `urlParams` behaves as Last visited: the apps open links anyway. */
    val startup get() = StartupLocation.from(startupLocation)?.takeIf { it != StartupLocation.UrlParams } ?: StartupLocation.LastVisited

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

/** Where the map opens at launch. The web's From URL isn't offered; see 11's open questions. */
enum class StartupLocation(val id: String) {
    LastVisited("lastVisited"), LocateMe("locateMe"), UrlParams("urlParams");

    companion object {
        fun from(id: String?) = entries.find { it.id == id }
    }
}

/** The web's `persistedCamera`: `{ center: [lng, lat], zoom, bearing, pitch }`. */
@Serializable
data class StoredCamera(val center: List<Double>, val zoom: Double, val bearing: Double = 0.0, val pitch: Double = 0.0) {
    fun toMapCamera(): MapCamera? =
        if (center.size == 2) MapCamera(lat = center[1], lng = center[0], zoom = zoom, bearing = bearing, pitch = pitch) else null

    companion object {
        fun of(camera: MapCamera) = StoredCamera(listOf(camera.lng, camera.lat), camera.zoom, camera.bearing, camera.pitch)
    }
}

class MapStore(storage: PreferenceStorage) {
    private val stored = storage.persisted(
        SETTINGS,
        read = { text -> text?.let { runCatching { storedJson.decodeFromString(MapSettings.serializer(), it) }.getOrNull() }?.migrated() ?: MapSettings() },
        write = { storedJson.encodeToString(MapSettings.serializer(), it) },
    )
    private val camera = storage.json<StoredCamera?>(CAMERA, null)
    private val parked = storage.json<Map<String, JsonElement>?>(PARKED, null)

    init {
        unparkCanvasSettings()
    }

    /** The values a canvas can override, as stored (an unchosen HD roads stays null). */
    fun canvasSettings(keys: List<String>): JsonObject {
        val all = Json.encodeToJsonElement(MapSettings.serializer(), settings.value).jsonObject
        return JsonObject(keys.associateWith { key -> if (key == "hdRoads") JsonPrimitive(settings.value.hdRoadsOn) else all[key] ?: JsonNull })
    }

    /**
     * A canvas's own map appearance: the user's values are parked on the device first, so a crash while a canvas is
     * open still hands them back at the next launch; null puts them back.
     */
    fun applyCanvasSettings(overrides: JsonObject?, keys: List<String>) {
        if (overrides == null) return unparkCanvasSettings()
        if (parked.value == null) {
            val all = Json.encodeToJsonElement(MapSettings.serializer(), settings.value).jsonObject
            parked.value = keys.associateWith { all[it] ?: JsonNull }
        }
        write(overrides.filterKeys { it in keys })
    }

    private fun unparkCanvasSettings() {
        val values = parked.value ?: return
        write(values)
        parked.value = null
    }

    private fun write(values: Map<String, JsonElement>) = update { current ->
        val merged = Json.encodeToJsonElement(MapSettings.serializer(), current).jsonObject + values
        runCatching { lenientJson.decodeFromJsonElement(MapSettings.serializer(), JsonObject(merged)) }.getOrDefault(current)
    }

    /** Where the map last came to rest, or null before it ever has. */
    val persistedCamera: MapCamera? get() = camera.value?.toMapCamera()

    fun saveCamera(at: MapCamera) {
        camera.value = StoredCamera.of(at)
    }

    val settings: StateFlow<MapSettings> = stored.flow

    /** Returns once the settings and the camera are the stored ones. */
    suspend fun awaitLoaded() {
        stored.awaitLoaded()
        camera.awaitLoaded()
    }

    fun update(change: (MapSettings) -> MapSettings) = stored.update(change)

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
        val CAMERA = stringPreferencesKey("map-camera")
        val PARKED = stringPreferencesKey("canvas-parked-map-settings")
        val lenientJson = Json { ignoreUnknownKeys = true; explicitNulls = false }
    }
}
