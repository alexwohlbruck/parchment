package app.parchment.lib.transit

import app.parchment.types.TransitRoute

// The web's lib/transit/station-lines.ts.

/** A line at a station, as the header draws it: dimmed when the board shows no run of it. */
data class StationLine(val route: TransitRoute, val inService: Boolean = true)

private fun bulletOf(route: TransitRoute) = BulletRoute(route.shortName?.ifEmpty { null } ?: route.longName.orEmpty(), route.color, id = route.id)

/**
 * The station's own lines (`via` station, or none from an older server) in bullet order. A line is in service when
 * the board couldn't judge ([known] false) or [running] holds it.
 */
fun ownStationLines(routes: List<TransitRoute>, running: Set<String>, known: Boolean): List<StationLine> =
    orderBullets(routes.filter { it.via == null || it.via == "station" }, read = ::bulletOf)
        .map { StationLine(it, inService = !known || it.id in running) }

/** Lines reached by a published transfer, in bullet order, then the nearby ones by distance and bullet order within. */
fun transferLinesOf(routes: List<TransitRoute>): List<StationLine> {
    val published = routes.filter { it.via == "transfer" }
    val walked = routes.filter { it.via == "nearby" }.sortedBy { it.distanceM ?: Double.POSITIVE_INFINITY }
    return (orderBullets(published, read = ::bulletOf) + orderBullets(walked, read = ::bulletOf)).map { StationLine(it) }
}
