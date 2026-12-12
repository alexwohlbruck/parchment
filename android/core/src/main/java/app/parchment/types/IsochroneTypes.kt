package app.parchment.types

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// The server's types/isochrone.types.ts: Barrelman's `/isochrone` contract.

enum class IsochroneMode(val id: String) { Walk("walk"), Bike("bike"), Car("car"), Transit("transit") }

/** Longest street-mode contour Barrelman computes, in seconds. */
const val MAX_STREET_DURATION = 10_800

/** Longest transit contour, in seconds. */
const val MAX_TRANSIT_DURATION = 7_200

fun maxDurationForMode(mode: IsochroneMode) = if (mode == IsochroneMode.Transit) MAX_TRANSIT_DURATION else MAX_STREET_DURATION

/** A `Polygon` or `MultiPolygon`, its coordinates left as JSON until the bands are cut. */
@Serializable
data class IsochroneGeometry(val type: String, val coordinates: JsonElement)

@Serializable
data class IsochroneFeatureProperties(
    val durationSeconds: Double,
    val durationMinutes: Double,
    val bucket: Int = 0,
    val stops: Int? = null,
)

@Serializable
data class IsochroneFeature(val properties: IsochroneFeatureProperties, val geometry: IsochroneGeometry? = null)

@Serializable
data class IsochroneCollection(val features: List<IsochroneFeature> = emptyList())

@Serializable
data class IsochroneMeta(val reachableStops: Int? = null)

@Serializable
data class IsochroneResponse(val isochrones: IsochroneCollection? = null, val meta: IsochroneMeta? = null)
