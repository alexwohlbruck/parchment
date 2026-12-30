package app.parchment.lib.map

import app.parchment.lib.layers.FRIENDS_LAYER
import app.parchment.lib.layers.NOTES_LAYER
import app.parchment.lib.layers.TRACKERS_LAYER
import app.parchment.lib.mapdaynight.DAYNIGHT_TEMPLATE_ID
import app.parchment.lib.transit.TRANSIT_GROUP_ID

/** The map engines the apps have, by the web's `MapEngine` ids. The web's others need a browser. */
enum class MapEngineId(val id: String) {
    MapLibre("maplibre"), Ressel("ressel");

    companion object {
        fun from(id: String?) = entries.find { it.id == id } ?: MapLibre
    }
}

/** The engine to run (`resolveMapEngine`): Ressel only where it is [offered] and has not [failed] to start, else MapLibre. */
fun resolveMapEngine(requested: MapEngineId, offered: Boolean, failed: Boolean): MapEngineId =
    if (requested == MapEngineId.Ressel && offered && !failed) MapEngineId.Ressel else MapEngineId.MapLibre

/** Settings of the map that not every engine can follow. */
enum class MapSwitch { Buildings3d, Objects3d, Seasons, HdRoads, IndoorMaps, Labels, PoiStyle, Projection, PointerGestures }

/** A switch the engine in use can't follow isn't shown; its value is kept for the one that can. */
fun MapEngineId.follows(switch: MapSwitch): Boolean = this == MapEngineId.MapLibre || switch in RESSEL_SWITCHES

/** The same for the layer sheet's own rows. */
fun MapEngineId.draws(layerId: String): Boolean = this == MapEngineId.MapLibre || layerId in RESSEL_LAYERS

private val RESSEL_SWITCHES = setOf(MapSwitch.Buildings3d, MapSwitch.Objects3d, MapSwitch.IndoorMaps, MapSwitch.Labels)
private val RESSEL_LAYERS = setOf("basemap-pois", "basemap-labels", FRIENDS_LAYER, TRACKERS_LAYER, NOTES_LAYER, TRANSIT_GROUP_ID, DAYNIGHT_TEMPLATE_ID)
