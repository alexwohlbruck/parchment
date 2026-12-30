package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import app.parchment.components.map.tools.hex
import app.parchment.types.IsochroneGeometry
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Geometry
import org.maplibre.geojson.MultiPolygon
import org.maplibre.geojson.Polygon

// The web's ask-reach source and its fill and line layers: the area a travel-time question searched.

private const val SOURCE = "ask-reach"
private const val FILL_LAYER = "ask-reach-fill-layer"
private const val LINE_LAYER = "ask-reach-line-layer"

/** [reach] in the [accent] under the cited places, while Ask shows on the map; re-added after a style load. */
@Composable
fun AskReachLayerEffect(canvas: MapCanvasState, reach: IsochroneGeometry?, accent: Color) {
    NeedsMapLibre(canvas, reach != null)
    DisposableEffect(canvas) { onDispose { canvas.loadedStyle?.style?.removeReach() } }
    LaunchedEffect(canvas.loadedStyle, reach, accent) {
        val style = canvas.loadedStyle?.style ?: return@LaunchedEffect
        style.removeReach()
        val geometry = reach?.let(::geometryOf) ?: return@LaunchedEffect
        val color = accent.hex()
        style.addSource(GeoJsonSource(SOURCE, FeatureCollection.fromFeature(Feature.fromGeometry(geometry))))
        style.addInSlot(FillLayer(FILL_LAYER, SOURCE).withProperties(PropertyFactory.fillColor(color), PropertyFactory.fillOpacity(0.12f)), "route")
        style.addInSlot(
            LineLayer(LINE_LAYER, SOURCE).withProperties(
                PropertyFactory.lineColor(color),
                PropertyFactory.lineWidth(1.5f),
                PropertyFactory.lineOpacity(0.65f),
                PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
            ),
            "route",
        )
    }
}

private fun geometryOf(reach: IsochroneGeometry): Geometry? = runCatching {
    val json = """{"type":"${reach.type}","coordinates":${reach.coordinates}}"""
    when (reach.type) {
        "Polygon" -> Polygon.fromJson(json)
        "MultiPolygon" -> MultiPolygon.fromJson(json)
        else -> null
    }
}.getOrNull()

private fun Style.removeReach() {
    removeLayer(LINE_LAYER)
    removeLayer(FILL_LAYER)
    removeSource(SOURCE)
}
