package app.parchment.lib.place

/** The zoom a place's page opens a point place at. */
const val PLACE_POINT_ZOOM = 17.0

/** The zoom for a place with neither a point nor bounds to fit. */
const val PLACE_AREA_ZOOM = 16.0

const val PLACE_FIT_DURATION_MS = 1200
const val PLACE_FIT_MAX_ZOOM = 19.0

/** Whether a place's camera fits its bounds rather than flying to its centre. */
fun fitsBounds(geometryType: String?, hasBounds: Boolean) =
    hasBounds && geometryType in setOf("polygon", "multipolygon", "linestring")

/** The fly-to zoom for a place that isn't fitted. */
fun placeZoom(geometryType: String?) = if (geometryType == "point") PLACE_POINT_ZOOM else PLACE_AREA_ZOOM
