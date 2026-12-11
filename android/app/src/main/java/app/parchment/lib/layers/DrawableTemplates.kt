package app.parchment.lib.layers

/**
 * The top-level groups and ungrouped layers this app can draw. A row outside it is left out of the
 * layers sheet, so a switch never does nothing; Wildfires and Mapbox traffic each need a renderer of their own.
 */
val DRAWABLE_TEMPLATES = setOf(
    "default:group:cycling",
    "default:group:mapillary",
    "default:group:loom-transit",
    "default:group:transit",
    "default:group:terrain",
    "default:group:daynight",
    "default:group:timezone",
    "default:group:air-quality",
)

const val FRIENDS_LAYER = "default:friends-locations"
const val TRACKERS_LAYER = "default:trackers-locations"
const val NOTES_LAYER = "default:osm-notes"

/** Rows the layers sheet offers: the overlays, and Friends, Trackers and OSM notes, which draw themselves as markers. */
val SELECTABLE_TEMPLATES = DRAWABLE_TEMPLATES + FRIENDS_LAYER + TRACKERS_LAYER + NOTES_LAYER

private const val MAPLIBRE = "maplibre"

/** Whether the library's [templateId] layer (Friends, Trackers) is switched on. */
fun LayerLibrary.isLayerVisible(templateId: String): Boolean = layers.firstOrNull { it.id == templateId }?.visible ?: false

/** The top-level group a layer sits under, or the layer itself when ungrouped. */
fun LayerLibrary.rootOf(layer: Layer): String {
    var id = layer.groupId ?: return layer.id
    val seen = mutableSetOf<String>()
    while (seen.add(id)) id = group(id)?.parentGroupId ?: break
    return id
}

/** The user's own layers the map draws (`isOverlayLayer`), each already a MapLibre layer with its source inlined. */
fun LayerLibrary.customOverlays(): List<Layer> = layers.filter { layer ->
    layer.custom && layer.type !in LayerType.NON_OVERLAY && layer.configuration != null &&
        (layer.engine.isNullOrEmpty() || MAPLIBRE in layer.engine)
}

/** The library's layers drawn as style overlays, Day & night included, in the order the API lists them. */
fun LayerLibrary.overlayLayers(drawable: Set<String> = DRAWABLE_TEMPLATES): List<Layer> = layers.filter { layer ->
    layer.type !in LayerType.NON_OVERLAY &&
        (layer.engine.isNullOrEmpty() || MAPLIBRE in layer.engine) &&
        rootOf(layer) in drawable
}
