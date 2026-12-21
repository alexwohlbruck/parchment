package app.parchment.lib.map

/** A box in degrees. */
data class GeoBounds(val west: Double, val south: Double, val east: Double, val north: Double) {
    fun contains(lat: Double, lng: Double) = lat in south..north && lng in west..east

    fun encloses(other: GeoBounds) = other.west >= west && other.east <= east && other.south >= south && other.north <= north
}
