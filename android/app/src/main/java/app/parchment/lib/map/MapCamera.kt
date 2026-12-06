package app.parchment.lib.map

data class MapCamera(
    val lat: Double,
    val lng: Double,
    val zoom: Double,
    val bearing: Double = 0.0,
    val pitch: Double = 0.0,
) {
    companion object {
        /** The web's `MAX_PITCH`; the engine stops at 60 unless told otherwise. */
        const val MAX_PITCH = 85.0

        /** The web map store's first-launch camera. */
        val Default = MapCamera(lat = 21.851187958608364, lng = -44.808291513887866, zoom = 2.0)

        /** `<lat>,<lng>,<zoom>[,<bearing>,<pitch>]`, or null when malformed. */
        fun parse(text: String): MapCamera? {
            val parts = text.split(',').map { it.trim().toDoubleOrNull() ?: return null }
            if (parts.size !in 3..5) return null
            val (lat, lng, zoom) = parts
            if (lat !in -90.0..90.0 || lng !in -180.0..180.0) return null
            return MapCamera(lat, lng, zoom, parts.getOrElse(3) { 0.0 }, parts.getOrElse(4) { 0.0 })
        }
    }
}
