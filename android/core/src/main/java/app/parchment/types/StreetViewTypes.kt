package app.parchment.types

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The nearest Mapillary image to a point (`StreetImageryPreview`, server `types/place-widget.types.ts`). */
@Serializable
data class StreetImageryPreview(
    val imageId: String,
    val thumbUrl: String,
    val isPano: Boolean = false,
    val capturedAt: Long? = null,
    val compassAngle: Double? = null,
    val lat: Double,
    val lng: Double,
    val distanceMeters: Double? = null,
) {
    val position get() = Coordinates(lat, lng)
}

@Serializable
data class StreetImageryResponse(val preview: StreetImageryPreview? = null)

@Serializable
data class GraphPoint(val coordinates: List<Double> = emptyList()) {
    /** GeoJSON's `[lng, lat]`. */
    val position get() = coordinates.takeIf { it.size >= 2 }?.let { Coordinates(it[1], it[0]) }
}

@Serializable
data class GraphCreator(val username: String? = null)

@Serializable
data class GraphSequence(val id: String? = null)

/** One image from the Mapillary Graph API, with the fields street view asks for. */
@Serializable
data class StreetImage(
    val id: String,
    @SerialName("camera_type") val cameraType: String? = null,
    @SerialName("camera_parameters") val cameraParameters: List<Double>? = null,
    val width: Int? = null,
    val height: Int? = null,
    @SerialName("compass_angle") val compassAngle: Double? = null,
    @SerialName("computed_compass_angle") val computedCompassAngle: Double? = null,
    @SerialName("computed_rotation") val computedRotation: List<Double>? = null,
    val geometry: GraphPoint? = null,
    @SerialName("computed_geometry") val computedGeometry: GraphPoint? = null,
    @SerialName("captured_at") val capturedAt: Long? = null,
    val creator: GraphCreator? = null,
    /** The Graph API gives a bare id here, or an object on some fields lists. */
    val sequence: String? = null,
    @SerialName("is_pano") val isPano: Boolean? = null,
    @SerialName("thumb_1024_url") val thumb1024: String? = null,
    @SerialName("thumb_2048_url") val thumb2048: String? = null,
    @SerialName("thumb_original_url") val thumbOriginal: String? = null,
) {
    /** The SfM-corrected point, else the recorded one. */
    val position get() = computedGeometry?.position ?: geometry?.position

    /** The recorded heading, SfM-corrected where it can be. */
    val heading get() = computedCompassAngle ?: compassAngle ?: 0.0
}

@Serializable
data class GraphId(val id: String)

@Serializable
data class GraphIds(val data: List<GraphId> = emptyList())

@Serializable
data class GraphNeighbour(
    val id: String,
    val geometry: GraphPoint? = null,
    @SerialName("computed_geometry") val computedGeometry: GraphPoint? = null,
)

@Serializable
data class GraphNeighbours(val data: List<GraphNeighbour> = emptyList())
