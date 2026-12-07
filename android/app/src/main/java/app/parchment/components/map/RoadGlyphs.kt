package app.parchment.components.map

import app.parchment.lib.guidance.RoadGlyph
import app.parchment.types.Coordinates
import org.maplibre.android.style.sources.VectorSource
import org.maplibre.geojson.Point
import kotlin.math.abs

// The web's lane-guidance.service.ts: turn arrows painted on the road, from the detail tiles already loaded.

private const val DETAIL_SOURCE = "detail"
private const val ROAD_GLYPH_TILES = "road_glyphs"
private const val SEARCH_DEGREES = 0.0015

/** The painted turn arrows near [at] in the detail tiles already loaded; empty before the style or tiles are in. */
fun MapCanvasState.roadGlyphsNear(at: Coordinates): List<RoadGlyph> {
    val source = loadedStyle?.style?.getSourceAs<VectorSource>(DETAIL_SOURCE) ?: return emptyList()
    val features = runCatching { source.querySourceFeatures(arrayOf(ROAD_GLYPH_TILES), null) }.getOrNull() ?: return emptyList()
    return features.mapNotNull { feature ->
        val point = feature.geometry() as? Point ?: return@mapNotNull null
        if (abs(point.latitude() - at.lat) > SEARCH_DEGREES || abs(point.longitude() - at.lng) > SEARCH_DEGREES * 1.5) return@mapNotNull null
        val glyph = feature.getProperty("glyph")?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.startsWith("road-arrow") } ?: return@mapNotNull null
        val direction = feature.getProperty("direction")?.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull() ?: 0.0
        RoadGlyph(glyph, direction, Coordinates(point.latitude(), point.longitude()))
    }
}
