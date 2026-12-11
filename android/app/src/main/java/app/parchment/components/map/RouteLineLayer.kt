package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import app.parchment.lib.directions.getTravelModeCaseColor
import app.parchment.lib.directions.getTravelModeColor
import app.parchment.lib.library.ArrowPiece
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

// The read-only half of the web's services/layers/markers/route-builder-layer.ts, for a saved route's page.

/** A saved route's line, `[lng, lat]` pairs, in its mode's colours. */
data class RouteLineDrawing(val geometry: List<List<Double>>, val mode: String, val arrows: List<ArrowPiece> = emptyList())

private const val SOURCE = "route-builder-line"
private const val CASE_LAYER = "route-builder-line-case"
private const val LINE_LAYER = "route-builder-line-main"
private const val ENDS_SOURCE = "route-builder-wp-source"
private const val ENDS_LAYER = "route-builder-wp"
private const val START_IMAGE = "route-builder-wp-start"
private const val END_IMAGE = "route-builder-wp-end"

/** Draws [MapCanvasState.routeLine] after every style load, and removes it when the page closes. */
@Composable
internal fun RouteLineEffect(state: MapCanvasState) {
    val context = LocalContext.current
    LaunchedEffect(state.loadedStyle, state.routeLine) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        val drawing = state.routeLine?.takeIf { it.geometry.size > 1 }
        if (drawing == null) return@LaunchedEffect style.clearRouteLine()
        val points = drawing.geometry.map { Point.fromLngLat(it[0], it[1]) }
        style.getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(LineString.fromLngLats(points)) ?: style.addSource(GeoJsonSource(SOURCE, LineString.fromLngLats(points)))
        // Re-added in order, so the markers stay above the line.
        style.removeLayer(ENDS_LAYER)
        style.removeLayer(LINE_LAYER)
        style.removeLayer(CASE_LAYER)
        style.ensureLayer(line(CASE_LAYER, getTravelModeCaseColor(drawing.mode), 8f))
        style.ensureLayer(line(LINE_LAYER, getTravelModeColor(drawing.mode), 5f))
        style.drawRouteArrows("route-builder", drawing.arrows, ROUTE_ARROWS_BELOW)
        state.routeLinesDrawn++

        val renderer = MarkerRenderer(context)
        val handle = "#%06x".format(PaletteHue.Cobalt.shade(500) and 0xFFFFFF)
        if (style.getImage(START_IMAGE) == null) style.addImage(START_IMAGE, renderer.routeEndpoint(end = false, handle))
        if (style.getImage(END_IMAGE) == null) style.addImage(END_IMAGE, renderer.routeEndpoint(end = true, handle))
        val first = points.first()
        val last = points.last()
        // A closed loop starts and ends at one point, which shows one marker.
        val ends = listOfNotNull(first to START_IMAGE, (last to END_IMAGE).takeIf { first.coordinates() != last.coordinates() })
        val features = FeatureCollection.fromFeatures(ends.map { (point, image) -> Feature.fromGeometry(point).apply { addStringProperty("image", image) } })
        style.getSourceAs<GeoJsonSource>(ENDS_SOURCE)?.setGeoJson(features) ?: style.addSource(GeoJsonSource(ENDS_SOURCE, features))
        style.ensureLayer(
            SymbolLayer(ENDS_LAYER, ENDS_SOURCE).withProperties(
                PropertyFactory.iconImage(get("image")),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )
    }
}

private fun line(id: String, color: String, width: Float) = LineLayer(id, SOURCE).withProperties(
    PropertyFactory.lineColor(color),
    PropertyFactory.lineWidth(width),
    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
)

private fun Style.clearRouteLine() {
    clearRouteArrows("route-builder")
    removeLayer(ENDS_LAYER)
    removeLayer(LINE_LAYER)
    removeLayer(CASE_LAYER)
    removeSource(ENDS_SOURCE)
    removeSource(SOURCE)
}
