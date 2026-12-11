package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import app.parchment.lib.directions.getTravelModeCaseColor
import app.parchment.lib.directions.getTravelModeColor
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

// The web's services/layers/features/timeline-layer.service.ts and TimelineStopMarker.vue.

private const val PATHS_SOURCE = "timeline-paths"
private const val CASE_LAYER = "timeline-paths-case"
private const val LINE_LAYER = "timeline-paths-line"
private const val TRANSIT_SOURCE = "timeline-transit"
private const val TRANSIT_LAYER = "timeline-transit"
private const val STOPS_SOURCE = "timeline-stops"
private const val STOPS_LAYER = "timeline-stops"

/**
 * Draws [MapCanvasState.timeline] after every style load: each trip in its mode's case and main colours in the `middle`
 * slot, each transit leg over it in its line's colour, and a plain pin at every stop above them. Nothing is left behind
 * when there's nothing to draw.
 */
@Composable
internal fun TimelineLayerEffect(state: MapCanvasState) {
    val context = LocalContext.current
    val badges = rememberPoiBadges()
    LaunchedEffect(state.loadedStyle, state.timeline, badges) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val style = loaded.style
        style.clearTimeline()
        val drawing = state.timeline?.takeIf { !it.isEmpty } ?: return@LaunchedEffect
        val lines = drawing.paths.map { path ->
            Feature.fromGeometry(LineString.fromLngLats(path.points.map { Point.fromLngLat(it.lng, it.lat) })).apply {
                addStringProperty("mode", path.mode)
                addStringProperty("case", getTravelModeCaseColor(path.mode))
                addStringProperty("main", getTravelModeColor(path.mode))
            }
        }
        style.addSource(GeoJsonSource(PATHS_SOURCE, FeatureCollection.fromFeatures(lines)))
        style.addInSlot(line(CASE_LAYER, PATHS_SOURCE, "case", 8f), "middle")
        style.addInSlot(line(LINE_LAYER, PATHS_SOURCE, "main", 6f), "middle")
        if (drawing.rides.isNotEmpty()) {
            val rides = drawing.rides.map { ride ->
                Feature.fromGeometry(LineString.fromLngLats(ride.points.map { Point.fromLngLat(it.lng, it.lat) })).apply {
                    addStringProperty("color", ride.color?.let { "#" + it.removePrefix("#") } ?: getTravelModeColor("transit"))
                }
            }
            style.addSource(GeoJsonSource(TRANSIT_SOURCE, FeatureCollection.fromFeatures(rides)))
            style.addInSlot(line(TRANSIT_LAYER, TRANSIT_SOURCE, "color", 4f), "middle")
        }

        val (palette, metrics) = badges ?: return@LaunchedEffect
        val flavor = loaded.source.flavor
        val colors = palette.colors("default", flavor) ?: return@LaunchedEffect
        val image = "timeline-stop|$flavor"
        if (style.getImage(image) == null) style.addImage(image, MarkerRenderer(context).badge("lucide", "MapPin", colors, metrics))
        val pins = drawing.stops.map { Feature.fromGeometry(Point.fromLngLat(it.lng, it.lat)) }
        style.addSource(GeoJsonSource(STOPS_SOURCE, FeatureCollection.fromFeatures(pins)))
        style.ensureLayer(
            SymbolLayer(STOPS_LAYER, STOPS_SOURCE).withProperties(
                PropertyFactory.iconImage(image),
                PropertyFactory.iconAllowOverlap(true),
                PropertyFactory.iconIgnorePlacement(true),
            ),
        )
    }
}

private fun line(id: String, source: String, colorKey: String, width: Float) = LineLayer(id, source).withProperties(
    PropertyFactory.lineColor(Expression.toColor(Expression.get(colorKey))),
    PropertyFactory.lineWidth(width),
    PropertyFactory.lineOpacity(1f),
    PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
    PropertyFactory.lineOcclusionOpacity(0.5f),
)

private fun Style.clearTimeline() {
    listOf(STOPS_LAYER, TRANSIT_LAYER, LINE_LAYER, CASE_LAYER).forEach { removeLayer(it) }
    listOf(STOPS_SOURCE, TRANSIT_SOURCE, PATHS_SOURCE).forEach { removeSource(it) }
}
