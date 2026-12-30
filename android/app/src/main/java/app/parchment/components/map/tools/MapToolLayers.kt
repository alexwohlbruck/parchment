package app.parchment.components.map.tools

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.NeedsMapLibre
import app.parchment.components.map.addInSlot
import app.parchment.lib.color.adjustLightness
import app.parchment.lib.isochrone.IsochroneBand
import app.parchment.lib.map.GROUND_PROFILE_PROPERTY
import app.parchment.lib.map.OVER_BUILDINGS_PROPERTIES
import app.parchment.lib.map.groundProfile
import app.parchment.lib.isochrone.bandsOutermostFirst
import app.parchment.lib.measure.circleRing
import app.parchment.lib.measure.isClosedPath
import app.parchment.stores.map.RadiusState
import app.parchment.types.Coordinates
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

// The web's lib/layers/tool-layers.ts.

private const val MEASURE_LINE_SOURCE = "measure-line"
private const val MEASURE_FILL_SOURCE = "measure-fill"
private const val MEASURE_FILL_LAYER = "measure-fill-layer"
private const val MEASURE_CASE_LAYER = "measure-line-case"
private const val MEASURE_LINE_LAYER = "measure-line-layer"
private const val RADIUS_SOURCE = "radius-circle"
private const val RADIUS_FILL_LAYER = "radius-fill-layer"
private const val RADIUS_LINE_LAYER = "radius-line-layer"
private const val ISOCHRONE_SOURCE = "isochrone-bands"
private const val ISOCHRONE_FILL_LAYER = "isochrone-fill-layer"
private const val ISOCHRONE_LINE_LAYER = "isochrone-line-layer"
private const val AREA_FILL_OPACITY = 0.18f
private const val CASE_DARKEN = -22.0
private const val SLOT = "route"

private val LAYERS = listOf(MEASURE_FILL_LAYER, MEASURE_CASE_LAYER, MEASURE_LINE_LAYER, RADIUS_FILL_LAYER, RADIUS_LINE_LAYER, ISOCHRONE_FILL_LAYER, ISOCHRONE_LINE_LAYER)
private val SOURCES = listOf(MEASURE_LINE_SOURCE, MEASURE_FILL_SOURCE, RADIUS_SOURCE, ISOCHRONE_SOURCE)

/** What the tools have committed to the map; a drag in progress draws on the overlay and leaves this alone. */
data class ToolDrawing(
    val measure: List<Coordinates> = emptyList(),
    val radius: RadiusState? = null,
    val bands: List<IsochroneBand> = emptyList(),
)

fun Color.hex() = "#%06x".format(toArgb() and 0xFFFFFF)

/**
 * The tools' lines and fills as style layers in the route slot, set once per committed change (never per frame) and
 * redrawn after a style load or an accent change.
 */
@Composable
internal fun MapToolLayersEffect(canvas: MapCanvasState, drawing: ToolDrawing?, accent: Color) {
    NeedsMapLibre(canvas, drawing != null)
    DisposableEffect(canvas) {
        onDispose { canvas.loadedStyle?.style?.removeToolLayers() }
    }
    LaunchedEffect(canvas.loadedStyle, drawing, accent) {
        val style = canvas.loadedStyle?.style ?: return@LaunchedEffect
        style.removeToolLayers()
        drawing ?: return@LaunchedEffect
        val color = accent.hex()
        style.showMeasure(drawing.measure, color)
        drawing.radius?.let { style.showRadius(it, color) }
        style.showBands(drawing.bands, color)
    }
}

private fun Style.removeToolLayers() {
    LAYERS.forEach { removeLayer(it) }
    SOURCES.forEach { removeSource(it) }
}

private fun lngLats(points: List<Coordinates>) = points.map { Point.fromLngLat(it.lng, it.lat) }

private fun Style.showMeasure(points: List<Coordinates>, color: String) {
    if (points.size < 2) return
    addSource(GeoJsonSource(MEASURE_LINE_SOURCE, grounded(LineString.fromLngLats(lngLats(points)), listOf(points))))
    if (isClosedPath(points)) {
        addSource(GeoJsonSource(MEASURE_FILL_SOURCE, Polygon.fromLngLats(listOf(lngLats(points)))))
        addInSlot(fill(MEASURE_FILL_LAYER, MEASURE_FILL_SOURCE, color), SLOT)
    }
    addLine(line(MEASURE_CASE_LAYER, MEASURE_LINE_SOURCE, adjustLightness(color, CASE_DARKEN), 6f))
    addLine(line(MEASURE_LINE_LAYER, MEASURE_LINE_SOURCE, color, 3f))
}

private fun Style.showRadius(radius: RadiusState, color: String) {
    val center = radius.center ?: return
    if (radius.meters <= 0) return
    val ring = circleRing(center, radius.meters)
    addSource(GeoJsonSource(RADIUS_SOURCE, grounded(Polygon.fromLngLats(listOf(lngLats(ring))), listOf(ring))))
    addInSlot(fill(RADIUS_FILL_LAYER, RADIUS_SOURCE, color), SLOT)
    addLine(line(RADIUS_LINE_LAYER, RADIUS_SOURCE, color, 3f))
}

private fun Style.showBands(bands: List<IsochroneBand>, color: String) {
    if (bands.isEmpty()) return
    val features = bandsOutermostFirst(bands).flatMap { band ->
        band.polygons.map { rings ->
            Feature.fromGeometry(Polygon.fromLngLats(rings.map(::lngLats))).apply {
                addNumberProperty("bucket", band.bucket)
                addNumberProperty("opacity", band.opacity)
                addStringProperty(GROUND_PROFILE_PROPERTY, groundProfile(rings))
            }
        }
    }
    addSource(GeoJsonSource(ISOCHRONE_SOURCE, FeatureCollection.fromFeatures(features)))
    addInSlot(
        FillLayer(ISOCHRONE_FILL_LAYER, ISOCHRONE_SOURCE).withProperties(
            PropertyFactory.fillColor(color),
            PropertyFactory.fillOpacity(Expression.get("opacity")),
        ),
        SLOT,
    )
    addLine(line(ISOCHRONE_LINE_LAYER, ISOCHRONE_SOURCE, color, 1.5f).withProperties(PropertyFactory.lineOpacity(0.65f)))
}

private fun grounded(geometry: org.maplibre.geojson.Geometry, lines: List<List<Coordinates>>) =
    Feature.fromGeometry(geometry).apply { addStringProperty(GROUND_PROFILE_PROPERTY, groundProfile(lines)) }

/** A line the user drew, over the 3D buildings as the web's `drawnOverlayLayer`. */
private fun Style.addLine(layer: Layer) {
    addInSlot(layer, SLOT)
    setLayerPropertiesFromJson(layer.id, OVER_BUILDINGS_PROPERTIES)
}

private fun fill(id: String, source: String, color: String): Layer =
    FillLayer(id, source).withProperties(PropertyFactory.fillColor(color), PropertyFactory.fillOpacity(AREA_FILL_OPACITY))

private fun line(id: String, source: String, color: String, width: Float): LineLayer = LineLayer(id, source).withProperties(
    PropertyFactory.lineColor(color),
    PropertyFactory.lineWidth(width),
    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
)
