package app.parchment.components.map

import app.parchment.lib.guidance.RoadGlyph
import app.parchment.types.Coordinates
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.Style
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.Point

// The web's lane-guidance.service.ts: turn arrows painted on the road, from the detail tiles already loaded.

private const val DETAIL_SOURCE = "detail"
private const val ROAD_GLYPH_TILES = "road_glyphs"
private const val SEARCH_LAT = 0.0015
private const val SEARCH_LNG = 0.00225

/**
 * Reads the painted turn arrows near [at] from the detail tiles already loaded, between frames on the render thread,
 * and calls [onRead] on the main thread; with none before the style or tiles are in.
 */
fun MapCanvasState.readRoadGlyphs(at: Coordinates, onRead: (List<RoadGlyph>) -> Unit) = loadedStyle?.style.readRoadGlyphs(at, onRead)

/** The same read on any map's [Style], such as the car's. */
fun Style?.readRoadGlyphs(at: Coordinates, onRead: (List<RoadGlyph>) -> Unit) {
    val source = this?.getSourceAs<VectorSource>(DETAIL_SOURCE) ?: return onRead(emptyList())
    val bounds = LatLngBounds.from(at.lat + SEARCH_LAT, at.lng + SEARCH_LNG, at.lat - SEARCH_LAT, at.lng - SEARCH_LNG)
    source.querySourceFeaturesAsync(arrayOf(ROAD_GLYPH_TILES), bounds, null) { features -> onRead(roadGlyphs(features)) }
}

/** A parent and a child tile both hold an arrow where they overlap, so each counts once. */
private fun roadGlyphs(features: Array<Feature>): List<RoadGlyph> = features.mapNotNull { feature ->
    val point = feature.geometry() as? Point ?: return@mapNotNull null
    val glyph = feature.getProperty("glyph")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.startsWith("road-arrow") } ?: return@mapNotNull null
    val direction = feature.getProperty("direction")?.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull() ?: 0.0
    RoadGlyph(glyph, direction, Coordinates(point.latitude(), point.longitude()))
}.distinctBy { "${"%.6f".format(it.position.lat)},${"%.6f".format(it.position.lng)},${it.glyph}" }
