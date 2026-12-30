package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.parchment.lib.mapstyle.basemapPoiLook
import app.parchment.lib.transit.portolan.DrawnBullet
import app.parchment.lib.transit.routeHex
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.interpolate
import org.maplibre.android.style.expressions.Expression.linear
import org.maplibre.android.style.expressions.Expression.stop
import org.maplibre.android.style.expressions.Expression.switchCase
import org.maplibre.android.style.expressions.Expression.literal
import org.maplibre.android.style.expressions.Expression.zoom
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

// The plain overlay branch of the web's route-isolation.service.ts, and lib/transit/stop-overlay.ts.

/**
 * A line page's map: [line] is `[lng, lat]` pairs (the running span, else the whole shape), [color] GTFS hex, and
 * [stops] the served stops. [override] is the running span when the line leaves the track its tiles draw.
 */
data class TransitLineDrawing(
    val key: String,
    val routeId: String,
    val color: String?,
    val line: List<List<Double>>?,
    val stops: List<TransitLineStop>,
    val override: List<List<Double>>? = null,
)

/** A stop on the line, with the bullets its station label carries when the network draws it. */
data class TransitLineStop(val name: String, val lat: Double, val lng: Double, val bullets: List<DrawnBullet> = emptyList())

private const val LINE_SOURCE = "route-detail-shape"
private const val LINE_LAYER = "route-detail-line"
private const val STOPS_SOURCE = "route-detail-stops"
private const val CIRCLES_LAYER = "route-detail-stops-circles"
private const val LABELS_LAYER = "route-detail-stops-labels"
internal const val DEFAULT_LINE_COLOR = "#007cbf"
private const val SELECTED_PIN = "selected-poi"
internal val LABEL_INK = mapOf("light" to "#283043", "dark" to "#E9EBF2")

/** Draws [MapCanvasState.transitLine] after every style load: the line in the `route` slot, its stops under the pin. */
@Composable
internal fun TransitLineEffect(state: MapCanvasState) {
    LaunchedEffect(state.loadedStyle, state.transitLine, state.networkDrawsLine) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val style = loaded.style
        style.clearTransitLine()
        val drawing = state.transitLine?.takeUnless { state.networkDrawsLine } ?: return@LaunchedEffect
        val color = drawing.color?.ifEmpty { null }?.let(::routeHex) ?: DEFAULT_LINE_COLOR
        drawing.line?.takeIf { it.size >= 2 }?.let { line ->
            // A sparse shape loses segments that cross a tile with no vertex, unless nothing simplifies it away.
            style.addSource(GeoJsonSource(LINE_SOURCE, LineString.fromLngLats(line.map { Point.fromLngLat(it[0], it[1]) }), GeoJsonOptions().withTolerance(0f).withBuffer(128)))
            style.addInSlot(
                LineLayer(LINE_LAYER, LINE_SOURCE).withProperties(
                    PropertyFactory.lineColor(color),
                    PropertyFactory.lineWidth(interpolate(linear(), zoom(), stop(10, 1.0), stop(13, 2.0), stop(15, 3.0), stop(16, 3.6))),
                    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
                    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                ),
                "route",
            )
        }
        if (drawing.stops.isEmpty()) return@LaunchedEffect
        val last = drawing.stops.lastIndex
        val features = drawing.stops.mapIndexed { i, stop ->
            Feature.fromGeometry(Point.fromLngLat(stop.lng, stop.lat)).apply {
                addStringProperty("name", stop.name)
                addBooleanProperty("isTerminus", i == 0 || i == last)
            }
        }
        style.addSource(GeoJsonSource(STOPS_SOURCE, FeatureCollection.fromFeatures(features)))
        val terminus = get("isTerminus")
        style.ensureLayer(
            CircleLayer(CIRCLES_LAYER, STOPS_SOURCE).withProperties(
                PropertyFactory.circleRadius(switchCase(terminus, literal(6f), literal(4f))),
                PropertyFactory.circleColor("#FFFFFF"),
                PropertyFactory.circleStrokeWidth(switchCase(terminus, literal(3f), literal(2.5f))),
                PropertyFactory.circleStrokeColor(color),
            ),
            listOf(SELECTED_PIN),
        )
        val flavor = if (loaded.source.flavor == "dark") "dark" else "light"
        style.ensureLayer(
            SymbolLayer(LABELS_LAYER, STOPS_SOURCE).withProperties(
                PropertyFactory.textField(get("name")),
                PropertyFactory.textFont(basemapPoiLook(style.json)?.layout?.get("text-font")?.let { lenientFonts(it.toString()) } ?: arrayOf("DIN Pro Medium", "Arial Unicode MS Regular")),
                PropertyFactory.textSize(11f),
                PropertyFactory.textOffset(arrayOf(1f, 0f)),
                PropertyFactory.textAnchor(Property.TEXT_ANCHOR_LEFT),
                PropertyFactory.textMaxWidth(12f),
                PropertyFactory.textColor(LABEL_INK.getValue(flavor)),
                PropertyFactory.textHaloColor(LABEL_HALO.getValue(flavor)),
                PropertyFactory.textHaloWidth(1.6f),
            ),
            listOf(SELECTED_PIN),
        )
    }
}

private fun Style.clearTransitLine() {
    listOf(LABELS_LAYER, CIRCLES_LAYER, LINE_LAYER).forEach { removeLayer(it) }
    listOf(STOPS_SOURCE, LINE_SOURCE).forEach { removeSource(it) }
}
