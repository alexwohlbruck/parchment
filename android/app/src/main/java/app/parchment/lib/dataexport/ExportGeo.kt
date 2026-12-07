package app.parchment.lib.dataexport

import app.parchment.lib.geofile.GeoFeature
import app.parchment.lib.geofile.GeoGeometry
import app.parchment.types.RouteBody

// `routeTrack` from the web's lib/data-export/export-geo.ts.

private fun routePositions(body: RouteBody): List<List<Double>> {
    val elevation = body.elevation
    val aligned = elevation?.size == body.geometry.size
    return body.geometry.mapIndexed { i, point -> if (aligned) listOf(point[0], point[1], elevation!![i]) else listOf(point[0], point[1]) }
}

/** A saved route as a line, with elevation where the route has it. */
fun routeTrack(name: String?, description: String?, mode: String, body: RouteBody) = GeoFeature(
    GeoGeometry.LineString(routePositions(body)),
    linkedMapOf(
        "name" to (name ?: ""),
        "description" to description,
        "mode" to mode,
        "distance" to body.stats?.distance,
        "duration" to body.stats?.duration,
    ),
)
