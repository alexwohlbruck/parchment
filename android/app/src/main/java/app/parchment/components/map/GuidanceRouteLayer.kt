package app.parchment.components.map

import android.annotation.SuppressLint
import android.content.Context
import org.maplibre.android.location.engine.LocationEngineDefault
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.parchment.components.map.markers.NavigationMarker
import kotlinx.coroutines.awaitCancellation
import androidx.compose.ui.platform.LocalContext
import app.parchment.lib.directions.segmentColors
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.RouteSpan
import app.parchment.types.Coordinates
import app.parchment.lib.guidance.StepGradient
import app.parchment.lib.guidance.TRAVELLED_CASE_COLOR
import app.parchment.lib.guidance.TRAVELLED_COLOR
import app.parchment.lib.guidance.drawnLine
import app.parchment.lib.guidance.drawnOffsetMeters
import app.parchment.lib.guidance.drawnProgress
import app.parchment.lib.guidance.laneOffset
import app.parchment.lib.guidance.routeGradient
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

// The web's services/guidance/guidance-route-layer.ts: the guided route with its travelled part greyed.

/** The route guidance follows, and how far along it the traveller has come, to the metre. */
/** [lineShown] is false in free roam, whose path ahead is only a guess and isn't drawn. */
data class GuidanceDrawing(val route: NavRoute, val travelled: Double, val lineShown: Boolean = true)

private const val SOURCE = "guidance-route"
private const val CASE_LAYER = "guidance-route-case"
private const val LINE_LAYER = "guidance-route"

/** Draws [MapCanvasState.guidance] after every style load, repainting the gradient as the travelled distance moves. */
@Composable
internal fun GuidanceRouteEffect(state: MapCanvasState, mapView: MapView) {
    val context = LocalContext.current
    LaunchedEffect(state.loadedStyle, state.guidance?.route) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        val drawing = state.guidance?.takeIf { it.lineShown } ?: return@LaunchedEffect style.clearGuidanceRoute()
        style.addGuidanceRoute(drawing.route)
    }
    LaunchedEffect(state.loadedStyle, state.guidance, state.deckHidden) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        val drawing = state.guidance?.takeIf { it.lineShown } ?: return@LaunchedEffect
        style.paintGuidanceRoute(drawing, state.deckHidden)
    }
    LaunchedEffect(state.loadedStyle, state.alternativeLine, state.guidance?.route) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        style.drawAlternative(state.alternativeLine?.takeIf { state.guidance != null })
    }
    LaunchedEffect(state.map, state.loadedStyle, state.guidance != null) {
        val map = state.map ?: return@LaunchedEffect
        if (state.loadedStyle == null) return@LaunchedEffect
        if (state.guidance == null) {
            map.locationComponent.takeIf { it.isLocationComponentActivated }?.locationEngine = LocationEngineDefault.getDefaultLocationEngine(context)
            return@LaunchedEffect
        }
        map.locationComponent.takeIf { it.isLocationComponentActivated }?.apply {
            locationEngine = null
            @SuppressLint("MissingPermission") // Activated only once location is allowed.
            isLocationComponentEnabled = false
        }
        val marker = NavigationMarker(map, mapView)
        state.showGuidancePuck = marker::draw
        try {
            awaitCancellation()
        } finally {
            if (state.showGuidancePuck == marker::draw) state.showGuidancePuck = null
            marker.remove()
            map.locationComponent.takeIf { it.isLocationComponentActivated && state.guidance == null }?.apply {
                locationEngine = LocationEngineDefault.getDefaultLocationEngine(context)
                @SuppressLint("MissingPermission")
                isLocationComponentEnabled = true
            }
        }
    }
}

/** [widthScale] widens the line for a screen seen from further away, as the car's. */
internal fun Style.addGuidanceRoute(route: NavRoute, widthScale: Double = 1.0) {
    val line = drawnLine(route)
    val geometry = LineString.fromLngLats(line.points.map { Point.fromLngLat(it.lng, it.lat) })
    removeLayer(LINE_LAYER)
    removeLayer(CASE_LAYER)
    removeSource(SOURCE)
    addSource(GeoJsonSource(SOURCE, geometry, GeoJsonOptions().withLineMetrics(true)))
    val offset = drawnOffsetMeters(route).takeIf { it != 0.0 }?.let { metres ->
        val stops = laneOffset(metres, route.points.firstOrNull()?.lat ?: 0.0)
        Expression.interpolate(Expression.exponential(2f), Expression.zoom(), *stops.map { Expression.stop(it.zoom, it.value) }.toTypedArray())
    }
    addInSlot(guidanceLine(CASE_LAYER, widths(12.0 to 6.0 * widthScale, 18.0 to 22.0 * widthScale), offset), "middle")
    addInSlot(guidanceLine(LINE_LAYER, widths(12.0 to 4.0 * widthScale, 18.0 to 16.0 * widthScale), offset), "middle")
}

private fun widths(vararg stops: Pair<Double, Double>) =
    Expression.interpolate(Expression.exponential(1.5f), Expression.zoom(), *stops.map { (zoom, width) -> Expression.stop(zoom, width) }.toTypedArray())

/** How strongly the route shows where buildings stand in front of it: half, so it reads through them. */
private const val OCCLUDED_OPACITY = 0.5f

private fun guidanceLine(id: String, width: Expression, offset: Expression?) = LineLayer(id, SOURCE).withProperties(
    PropertyFactory.lineWidth(width),
    PropertyFactory.lineOcclusionOpacity(OCCLUDED_OPACITY),
    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
    *listOfNotNull(offset?.let(PropertyFactory::lineOffset)).toTypedArray(),
)

internal fun Style.paintGuidanceRoute(drawing: GuidanceDrawing, hidden: List<RouteSpan>, accent: String? = null) {
    val route = drawing.route
    val progress = route.laneLine?.let(::drawnProgress)
    val main = routeGradient(route, drawing.travelled, { segmentColors(it.mode, it.lineColor, accent).main }, TRAVELLED_COLOR, progress, hidden)
    val case = routeGradient(route, drawing.travelled, { segmentColors(it.mode, it.lineColor, accent).case }, TRAVELLED_CASE_COLOR, progress, hidden)
    getLayer(LINE_LAYER)?.setProperties(PropertyFactory.lineGradient(step(main)))
    getLayer(CASE_LAYER)?.setProperties(PropertyFactory.lineGradient(step(case)))
}

private fun color(css: String): Expression =
    if (css.startsWith("rgba")) Expression.rgba(0, 0, 0, 0) else Expression.color(android.graphics.Color.parseColor(css))

private fun step(gradient: StepGradient): Expression =
    Expression.step(Expression.lineProgress(), color(gradient.base), *gradient.stops.map { Expression.stop(it.fraction, color(it.color)) }.toTypedArray())

private const val ALTERNATIVE_SOURCE = "guidance-alternative"

/** The web's `alternative-route-layer.ts`: a grey line under the route's case. */
private fun Style.drawAlternative(line: List<Coordinates>?) {
    removeLayer(ALTERNATIVE_SOURCE)
    removeSource(ALTERNATIVE_SOURCE)
    if (line == null || line.size < 2) return
    addSource(GeoJsonSource(ALTERNATIVE_SOURCE, LineString.fromLngLats(line.map { Point.fromLngLat(it.lng, it.lat) })))
    val layer = LineLayer(ALTERNATIVE_SOURCE, ALTERNATIVE_SOURCE).withProperties(
        PropertyFactory.lineColor(ALTERNATIVE_COLOR),
        PropertyFactory.lineOpacity(ALTERNATIVE_OPACITY),
        PropertyFactory.lineWidth(widths(12.0 to 4.0, 18.0 to 14.0)),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
    )
    if (getLayer(CASE_LAYER) != null) addLayerBelow(layer, CASE_LAYER) else addInSlot(layer, "middle")
}

internal const val ALTERNATIVE_COLOR = "#6b7280"
internal const val ALTERNATIVE_OPACITY = 0.55f

internal fun Style.clearGuidanceRoute() {
    removeLayer(LINE_LAYER)
    removeLayer(CASE_LAYER)
    removeSource(SOURCE)
}

