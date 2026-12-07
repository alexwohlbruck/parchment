package app.parchment.lib.transit

import app.parchment.lib.geo.buildPolylineDistances
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.time.parseIsoMillis
import app.parchment.types.Coordinates
import app.parchment.types.TransitVehiclePosition

// The sample watcher and tick of the web's transit-vehicles-layer.ts, without the map.

private const val MAX_BOOTSTRAP_AGE_MS = 120_000L
private const val STOPPED_M = 2.0
private const val MAX_SHAPES = 100

/** One track per vehicle, rebuilt from each poll and predicted every frame. */
class VehicleTrackSet {
    private val tracks = LinkedHashMap<String, TransitTrack>()
    private val shapes = object : LinkedHashMap<String, ShapeCache>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ShapeCache>?) = size > MAX_SHAPES
    }

    val ids: Set<String> get() = tracks.keys

    fun hasShape(feedId: String, routeId: String) = shapeKey(feedId, routeId) in shapes

    /** A route's shape as `[lng, lat]` pairs; vehicles snap to it from their next fix. */
    fun addShape(feedId: String, routeId: String, coordinates: List<List<Double>>) {
        val polyline = coordinates.filter { it.size >= 2 }.map { Coordinates(it[1], it[0]) }
        if (polyline.size < 2) return
        shapes[shapeKey(feedId, routeId)] = ShapeCache(polyline, buildPolylineDistances(polyline))
    }

    /** Takes a poll's vehicles; returns the routes whose shapes are missing, as `feedId` to `routeId`. */
    fun update(vehicles: List<TransitVehiclePosition>, now: Long, stops: List<ShapeStop> = emptyList()): Set<Pair<String, String>> {
        val missing = mutableSetOf<Pair<String, String>>()
        val seen = mutableSetOf<String>()
        for (vehicle in vehicles) {
            val row = vehicle.row() ?: continue
            seen += vehicle.vehicleId
            var existing = tracks[vehicle.vehicleId]
            if (existing != null && existing.lastSampleTimestamp == row.timestamp) continue
            val lastFix = existing?.fixes?.lastOrNull()
            if (existing != null && lastFix != null && distanceMeters(lastFix.lngLat, Coordinates(row.lat, row.lng)) < STOPPED_M) {
                existing.lastSampleTimestamp = row.timestamp
                existing.fixes = pushFix(existing.fixes, sampleFix(row))
                existing.drConfidence = 0.0
                continue
            }
            val shape = vehicle.routeId?.let { shapes[shapeKey(vehicle.feedId, it)] }
            if (existing == null) existing = bootstrap(vehicle, row, shape, now, stops)
            tracks[vehicle.vehicleId] = if (shape != null) buildConstrainedTrack(existing, row, shape, now, stops) else {
                vehicle.routeId?.let { missing += vehicle.feedId to it }
                buildFreeTrack(existing, row, now)
            }
        }
        tracks.keys.retainAll(seen)
        return missing
    }

    fun positions(now: Long): Map<String, Coordinates> = tracks.mapValues { (_, track) -> predictTransit(track, now) }

    /** True while any vehicle is still gliding; once none is, a frame loop can stop until the next fix. */
    fun isMoving(now: Long): Boolean = tracks.values.any { isGliding(it, now) }

    fun clear() = tracks.clear()

    /** The first sighting starts from the feed's previous snapshot when it's recent, so it moves before a second poll. */
    private fun bootstrap(vehicle: TransitVehiclePosition, row: SampleRow, shape: ShapeCache?, now: Long, stops: List<ShapeStop>): TransitTrack? {
        val previous = vehicle.previousPosition ?: return null
        val at = parseIsoMillis(vehicle.previousTimestamp) ?: return null
        if (row.timestamp - at >= MAX_BOOTSTRAP_AGE_MS) return null
        val prior = SampleRow(previous.lat, previous.lng, at, null, null, row.routeType, null, null)
        return if (shape != null) buildConstrainedTrack(null, prior, shape, now, stops) else buildFreeTrack(null, prior, now)
    }

    private fun shapeKey(feedId: String, routeId: String) = "$feedId:$routeId"
}

private fun TransitVehiclePosition.row(): SampleRow? {
    val at = parseIsoMillis(timestamp) ?: return null
    return SampleRow(position.lat, position.lng, at, speed, bearing, routeType, nextStopId, parseIsoMillis(nextStopArrival))
}
