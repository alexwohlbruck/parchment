package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

private const val PROFILE = "route-insights-profile"
private const val HOVER = "route-insights-hover"

/** The route lines' arrows, which the profile sits under; failing those, it goes above the line itself. */
private val UNDER_ARROWS = listOf("route-builder-edit-line-oneway", "route-builder-line-oneway")
private val LINES = listOf("route-builder-edit-line-main", "route-builder-line-main")

/** `useRouteInsightsLayer`: the line coloured by the chart's profile, and the chart's scrub point above it. */
@Composable
internal fun RouteInsightsEffect(state: MapCanvasState) {
    val store = LocalAppContainer.current.routeInsightsStore
    val profile by store.profile.collectAsStateWithLifecycle()
    val hover by store.hover.collectAsStateWithLifecycle()
    val color by store.color.collectAsStateWithLifecycle()
    LaunchedEffect(state.loadedStyle, profile, state.routeLinesDrawn) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        style.removeLayer(PROFILE)
        style.removeSource(PROFILE)
        val drawn = profile?.takeIf { it.geometry.size > 1 } ?: return@LaunchedEffect
        style.addSource(GeoJsonSource(PROFILE, LineString.fromLngLats(drawn.geometry.map { Point.fromLngLat(it[0], it[1]) }),
            GeoJsonOptions().withLineMetrics(true)))
        val layer = LineLayer(PROFILE, PROFILE).withProperties(
            PropertyFactory.lineWidth(5f),
            PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            PropertyFactory.lineGradient(gradient(drawn.stops)),
        )
        val arrows = UNDER_ARROWS.firstOrNull { style.getLayer(it) != null }
        val line = LINES.firstOrNull { style.getLayer(it) != null }
        when {
            arrows != null -> style.addLayerBelow(layer, arrows)
            line != null -> style.addLayerAbove(layer, line)
            else -> style.ensureLayer(layer, ROUTE_ARROWS_BELOW)
        }
    }
    LaunchedEffect(state.loadedStyle, hover, color) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        style.removeLayer(HOVER)
        style.removeSource(HOVER)
        val point = hover?.takeIf { it.size >= 2 } ?: return@LaunchedEffect
        style.addSource(GeoJsonSource(HOVER, Point.fromLngLat(point[0], point[1])))
        style.ensureLayer(
            CircleLayer(HOVER, HOVER).withProperties(
                PropertyFactory.circleRadius(6f),
                PropertyFactory.circleColor("#ffffff"),
                PropertyFactory.circleStrokeColor(color),
                PropertyFactory.circleStrokeWidth(3f),
                PropertyFactory.circlePitchAlignment(Property.CIRCLE_PITCH_ALIGNMENT_MAP),
            ),
            ROUTE_ARROWS_BELOW,
        )
    }
}
