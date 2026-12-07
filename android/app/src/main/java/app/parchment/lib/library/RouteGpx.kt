package app.parchment.lib.library

import app.parchment.lib.dataexport.routeTrack
import app.parchment.lib.geofile.GpxRoute
import app.parchment.lib.geofile.GpxRoutePoint
import app.parchment.lib.geofile.toGpx
import app.parchment.types.RouteBody

// The web's lib/library/route-gpx.ts.

const val GPX_MIME = "application/gpx+xml"

/**
 * A route as GPX: its waypoints as a `<rte>`, for devices that navigate point to point, and its full path as a
 * `<trk>`, for those that follow lines.
 */
fun routeGpx(name: String, description: String?, mode: String, body: RouteBody): String {
    val track = routeTrack(name, description, mode, body)
    val points = body.waypoints.map { GpxRoutePoint(listOf(it.lng, it.lat), it.name) }
    return toGpx(if (body.geometry.size > 1) listOf(track) else emptyList(), name, listOf(GpxRoute(name, points)))
}
