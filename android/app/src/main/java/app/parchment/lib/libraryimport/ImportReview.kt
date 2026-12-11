package app.parchment.lib.libraryimport

import app.parchment.lib.geo.haversineMeters

// The web's lib/library/import/import-review.ts: counting what was found, and where to search for the rest.

data class LatLng(val lat: Double, val lng: Double)

data class ListCounts(val total: Int = 0, val found: Int = 0, val guessed: Int = 0, val missing: Int = 0)

fun countList(list: ImportList, resolved: Map<String, ResolvedCandidate>): ListCounts {
    var found = 0
    var guessed = 0
    var missing = 0
    for (entry in list.entries) {
        when (resolved[entry.key]?.status ?: ImportStatus.Missing) {
            ImportStatus.Guessed -> guessed++
            ImportStatus.Missing -> missing++
            else -> found++
        }
    }
    return ListCounts(list.entries.size, found, guessed, missing)
}

private const val ANCHOR_RADIUS_M = 100_000.0
private const val MAX_ANCHORS = 4

/** Guesses are left out: one in the wrong city would pull every later search after it. */
private fun placedPoints(entries: List<ImportEntry>, resolved: Map<String, ResolvedCandidate>): List<LatLng> = entries.mapNotNull { entry ->
    resolved[entry.key]?.takeIf { it.status != ImportStatus.Guessed }?.place?.let { LatLng(it.lat, it.lng) }
}

/** The middle of the places already placed among these entries, to steer name searches for the rest. */
fun placedCenter(entries: List<ImportEntry>, resolved: Map<String, ResolvedCandidate>): LatLng? {
    val points = placedPoints(entries, resolved).ifEmpty { return null }
    return LatLng(points.sumOf { it.lat } / points.size, points.sumOf { it.lng } / points.size)
}

/** Lists with coordinates first, so every later list has somewhere to search near. */
fun listOrder(lists: List<ImportList>): List<ImportList> =
    lists.sortedByDescending { list -> list.entries.count { it.lat != null }.toDouble() / maxOf(list.entries.size, 1) }

/** Entries that still need the server, those with coordinates first so they can steer the rest. */
fun resolveOrder(list: ImportList): List<ImportEntry> = list.entries.filter { it.lat != null } + list.entries.filter { it.lat == null }

/**
 * Where the places found so far gather, biggest group first, and then [fallback] unless it's in one of them. A list with
 * no positions of its own is searched around each in turn, since one middle of two cities is in neither.
 */
fun searchAnchors(entries: List<ImportEntry>, resolved: Map<String, ResolvedCandidate>, fallback: LatLng): List<LatLng> {
    data class Group(var lat: Double, var lng: Double, var count: Int)
    val groups = mutableListOf<Group>()
    for (point in placedPoints(entries, resolved)) {
        val group = groups.firstOrNull { haversineMeters(it.lat, it.lng, point.lat, point.lng) <= ANCHOR_RADIUS_M }
        if (group == null) {
            groups += Group(point.lat, point.lng, 1)
            continue
        }
        group.lat = (group.lat * group.count + point.lat) / (group.count + 1)
        group.lng = (group.lng * group.count + point.lng) / (group.count + 1)
        group.count++
    }
    val anchors = groups.sortedByDescending { it.count }.map { LatLng(it.lat, it.lng) }.toMutableList()
    if (anchors.none { haversineMeters(it.lat, it.lng, fallback.lat, fallback.lng) <= ANCHOR_RADIUS_M }) anchors += fallback
    return anchors.take(MAX_ANCHORS)
}
