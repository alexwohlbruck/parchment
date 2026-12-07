package app.parchment.components.map

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.SystemClock
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.engine.LocationEngineDefault
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import app.parchment.lib.directions.getSegmentCaseColor
import app.parchment.lib.directions.getSegmentColor
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.StepGradient
import app.parchment.lib.guidance.TRAVELLED_CASE_COLOR
import app.parchment.lib.guidance.TRAVELLED_COLOR
import app.parchment.lib.guidance.drawnLine
import app.parchment.lib.guidance.drawnOffsetMeters
import app.parchment.lib.guidance.drawnProgress
import app.parchment.lib.guidance.laneOffset
import app.parchment.lib.guidance.routeGradient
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
data class GuidanceDrawing(val route: NavRoute, val travelled: Double)

private const val SOURCE = "guidance-route"
private const val CASE_LAYER = "guidance-route-case"
private const val LINE_LAYER = "guidance-route"

/** Draws [MapCanvasState.guidance] after every style load, repainting the gradient as the travelled distance moves. */
@Composable
internal fun GuidanceRouteEffect(state: MapCanvasState) {
    val context = LocalContext.current
    LaunchedEffect(state.loadedStyle, state.guidance?.route) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        val drawing = state.guidance ?: return@LaunchedEffect style.clearGuidanceRoute()
        style.addGuidanceRoute(drawing.route)
    }
    LaunchedEffect(state.loadedStyle, state.guidance) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        val drawing = state.guidance ?: return@LaunchedEffect
        style.paintGuidanceRoute(drawing)
    }
    LaunchedEffect(state.map, state.loadedStyle, state.guidance != null) {
        val map = state.map ?: return@LaunchedEffect
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        state.showGuidancePuck = if (state.guidance != null) puckDrawer(context, map, style) else {
            map.locationComponent.takeIf { it.isLocationComponentActivated }?.apply {
                locationEngine = LocationEngineDefault.getDefaultLocationEngine(context)
                renderMode = RenderMode.NORMAL
            }
            null
        }
    }
}

private fun Style.addGuidanceRoute(route: NavRoute) {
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
    addInSlot(guidanceLine(CASE_LAYER, widths(12.0 to 6.0, 18.0 to 22.0), offset), "middle")
    addInSlot(guidanceLine(LINE_LAYER, widths(12.0 to 4.0, 18.0 to 16.0), offset), "middle")
}

private fun widths(vararg stops: Pair<Double, Double>) =
    Expression.interpolate(Expression.exponential(1.5f), Expression.zoom(), *stops.map { (zoom, width) -> Expression.stop(zoom, width) }.toTypedArray())

private fun guidanceLine(id: String, width: Expression, offset: Expression?) = LineLayer(id, SOURCE).withProperties(
    PropertyFactory.lineWidth(width),
    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
    *listOfNotNull(offset?.let(PropertyFactory::lineOffset)).toTypedArray(),
)

private fun Style.paintGuidanceRoute(drawing: GuidanceDrawing) {
    val route = drawing.route
    val progress = route.laneLine?.let(::drawnProgress)
    val main = routeGradient(route, drawing.travelled, { getSegmentColor(it.mode, it.lineColor) }, TRAVELLED_COLOR, progress)
    val case = routeGradient(route, drawing.travelled, { getSegmentCaseColor(it.mode, it.lineColor) }, TRAVELLED_CASE_COLOR, progress)
    getLayer(LINE_LAYER)?.setProperties(PropertyFactory.lineGradient(step(main)))
    getLayer(CASE_LAYER)?.setProperties(PropertyFactory.lineGradient(step(case)))
}

private fun color(css: String): Expression =
    if (css.startsWith("rgba")) Expression.rgba(0, 0, 0, 0) else Expression.color(android.graphics.Color.parseColor(css))

private fun step(gradient: StepGradient): Expression =
    Expression.step(Expression.lineProgress(), color(gradient.base), *gradient.stops.map { Expression.stop(it.fraction, color(it.color)) }.toTypedArray())

private fun Style.clearGuidanceRoute() {
    removeLayer(LINE_LAYER)
    removeLayer(CASE_LAYER)
    removeSource(SOURCE)
}

/** The platform's own puck in course mode, placed where the engine puts the traveller rather than at the raw fix. */
@SuppressLint("MissingPermission")
private fun puckDrawer(context: Context, map: MapLibreMap, style: Style): (Double, Double, Double) -> Unit {
    val component = map.locationComponent
    if (!component.isLocationComponentActivated) component.activateLocationComponent(LocationComponentActivationOptions.builder(context, style).build())
    component.locationEngine = null
    component.isLocationComponentEnabled = true
    component.cameraMode = CameraMode.NONE
    component.renderMode = RenderMode.NORMAL
    var lastAt = 0L
    return draw@{ lat, lng, bearing ->
        component.isLocationComponentEnabled = !lat.isNaN()
        if (lat.isNaN()) return@draw
        val now = SystemClock.elapsedRealtime()
        if (now - lastAt < PUCK_UPDATE_MS) return@draw
        lastAt = now
        component.forceLocationUpdate(
            Location("guidance").apply {
                latitude = lat
                longitude = lng
                this.bearing = bearing.toFloat()
                accuracy = 0f
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            },
        )
    }
}

/** The component animates between updates over their interval, so a frame's worth of updates would never let it move. */
private const val PUCK_UPDATE_MS = 1_000L
