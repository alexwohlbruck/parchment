package app.parchment.wear.lib.glance

import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.widgets.NearbyCache
import app.parchment.lib.widgets.NearbyLine
import app.parchment.lib.widgets.NearbyStation
import app.parchment.lib.widgets.nearbyAt

/** The place Directions home goes to: Home, else the first frequent. */
fun homeOf(frequents: List<WatchPlace>): WatchPlace? = frequents.firstOrNull { it.kind == "home" } ?: frequents.firstOrNull()

/** The nearest station with a run still to come, its lines soonest first. */
fun nearestStation(nearby: NearbyCache?, nowMs: Long): NearbyStation? = nearby?.let { nearbyAt(nowMs, it.stations) }?.firstOrNull()

data class NextDeparture(val station: NearbyStation, val line: NearbyLine, val atMs: Long)

/** The soonest run from the nearest station: the small Departures widget's one line. */
fun nextDeparture(nearby: NearbyCache?, nowMs: Long): NextDeparture? {
    val station = nearestStation(nearby, nowMs) ?: return null
    val line = station.lines.first()
    return NextDeparture(station, line, line.departuresMs.first())
}
