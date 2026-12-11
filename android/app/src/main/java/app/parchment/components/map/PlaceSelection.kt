package app.parchment.components.map

import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.parchment.lib.layers.SLOTS_METADATA
import app.parchment.lib.map.interaction.parsePlanetilerOsmId
import app.parchment.lib.place.TappedPoi
import app.parchment.types.Coordinates
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point

/** The open place on the map, put there by [owner]: its pin at [center] and, for an area or a line, its [outline] as GeoJSON. */
data class MapSelection(val owner: Any, val center: Coordinates?, val outline: String?, val label: String? = null)

private const val PIN_SOURCE = "selected-poi"
private const val PIN_LAYER = "selected-poi"
internal const val PIN_IMAGE = "selected-poi"
/** The pin's tip sits 34.8 of its 41 points down, so a bottom anchor needs it moved down by the rest. */
internal const val PIN_TIP_OFFSET = 6.2f
private const val OUTLINE_SOURCE = "place-polygon-source-internal"
private const val OUTLINE_FILL = "place-polygon-fill-internal"
private const val OUTLINE_STROKE = "place-polygon-stroke-internal"
private const val FILL_OPACITY = 0.08f
private const val STROKE_OPACITY = 0.75f

/** The POI hit box, centred on the tap. */
private const val POI_HIT_BOX_DP = 44f

/**
 * Draws [selection] on the style: the outline in the `middle` (fill) and `top` (stroke) slots in the
 * [accent] colour, and the pin above every other layer. Null removes both.
 */
internal fun Style.showSelection(selection: MapSelection?, accent: Color) {
    val outline = selection?.outline
    if (outline == null) {
        removeLayer(OUTLINE_FILL)
        removeLayer(OUTLINE_STROKE)
        removeSource(OUTLINE_SOURCE)
    } else {
        (getSourceAs<GeoJsonSource>(OUTLINE_SOURCE) ?: GeoJsonSource(OUTLINE_SOURCE).also(::addSource)).setGeoJson(outline)
        val color = accent.toArgb()
        val fill = getLayerAs<FillLayer>(OUTLINE_FILL) ?: FillLayer(OUTLINE_FILL, OUTLINE_SOURCE).apply {
            setFilter(Expression.match(Expression.geometryType(), Expression.literal(false), Expression.stop("Polygon", true), Expression.stop("MultiPolygon", true)))
            addInSlot(this, "middle")
        }
        fill.setProperties(PropertyFactory.fillColor(color), PropertyFactory.fillOpacity(FILL_OPACITY))
        val stroke = getLayerAs<LineLayer>(OUTLINE_STROKE) ?: LineLayer(OUTLINE_STROKE, OUTLINE_SOURCE).apply {
            addInSlot(this, "top")
        }
        stroke.setProperties(
            PropertyFactory.lineColor(color),
            PropertyFactory.lineOpacity(STROKE_OPACITY),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineWidth(
                Expression.interpolate(
                    Expression.linear(), Expression.zoom(),
                    Expression.stop(10, 0.2), Expression.stop(18, 3), Expression.stop(21, 6),
                ),
            ),
        )
    }

    val center = selection?.center
    if (center == null) {
        removeLayer(PIN_LAYER)
        removeSource(PIN_SOURCE)
        return
    }
    val point = Point.fromLngLat(center.lng, center.lat)
    getSourceAs<GeoJsonSource>(PIN_SOURCE)?.setGeoJson(point) ?: addSource(GeoJsonSource(PIN_SOURCE, point))
    // Re-added each time so it stays above layers added since.
    removeLayer(PIN_LAYER)
    addLayer(
        SymbolLayer(PIN_LAYER, PIN_SOURCE).withProperties(
            PropertyFactory.iconImage(PIN_IMAGE),
            PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
            PropertyFactory.iconOffset(arrayOf(0f, PIN_TIP_OFFSET)),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ),
    )
}

/** Inserts [layer] before its slot's anchor layer, or on top when the style has none. */
internal fun Style.addInSlot(layer: Layer, slot: String) {
    if (slot == "route" && addInRouteBand(layer)) return
    val anchor = slotAnchors()[slot]?.takeIf { getLayer(it) != null }
    if (anchor != null) addLayerBelow(layer, anchor) else addLayer(layer)
}

internal fun Style.slotAnchors(): Map<String, String> = runCatching {
    val metadata = Json.parseToJsonElement(json).let { (it as JsonObject)["metadata"] as? JsonObject }
    (metadata?.get(SLOTS_METADATA) as? JsonObject).orEmpty()
        .mapNotNull { (slot, anchor) -> (anchor as? JsonPrimitive)?.takeIf { it.isString }?.let { slot to it.content } }
        .toMap()
}.getOrDefault(emptyMap())

/** The topmost feature under a tap on the style's clickable layers, as a POI, from the style's clickable layers, with its own point when it has one. */
internal fun MapLibreMap.poiAt(tap: PointF, density: Float, clickableLayers: List<String>): Pair<TappedPoi, Coordinates?>? {
    val style = style ?: return null
    val clickable = clickableLayers.toSet()
    // Topmost layer first, so an icon beats a dot drawn beneath it.
    val layers = style.layers.map { it.id }.filter { it in clickable }.asReversed()
    val half = POI_HIT_BOX_DP * density / 2
    val box = RectF(tap.x - half, tap.y - half, tap.x + half, tap.y + half)
    val feature = layers.firstNotNullOfOrNull { queryRenderedFeatures(box, it).firstOrNull() } ?: return null
    val osm = parsePlanetilerOsmId(feature.id()) ?: return null
    val name = if (feature.hasNonNullValueForProperty("name")) feature.getStringProperty("name") else null
    val point = (feature.geometry() as? Point)?.let { Coordinates(it.latitude(), it.longitude()) }
    return TappedPoi(osm.type, osm.osmId, name) to point
}
