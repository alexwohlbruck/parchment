package app.parchment.components.offline

import android.graphics.PointF
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.addInSlot
import app.parchment.components.map.tools.hex
import app.parchment.types.OfflineRegion
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

// `useOfflineRegionLayer` and the web's `AREA_FILL_LAYER_SPEC`, `AREA_LINE_LAYER_SPEC`.

private const val SOURCE = "offline-regions"
private const val FILL_LAYER = "offline-regions-fill-layer"
private const val LINE_LAYER = "offline-regions-line-layer"
private const val OPACITY = 0.1
private const val HIGHLIGHT_OPACITY = 0.28
private const val ID = "id"

/** Every listed area as a rectangle in the accent colour while the Offline maps page shows, the pressed one darker. */
@Composable
fun OfflineRegionLayerEffect(canvas: MapCanvasState, regions: List<OfflineRegion>, highlighted: String?, accent: Color) {
    DisposableEffect(canvas) { onDispose { canvas.loadedStyle?.style?.removeAreas() } }
    LaunchedEffect(canvas.loadedStyle, regions, highlighted, accent) {
        val style = canvas.loadedStyle?.style ?: return@LaunchedEffect
        style.removeAreas()
        if (regions.isEmpty()) return@LaunchedEffect
        val features = regions.map { region ->
            val b = region.bounds
            val ring = listOf(Point.fromLngLat(b.west, b.south), Point.fromLngLat(b.east, b.south), Point.fromLngLat(b.east, b.north), Point.fromLngLat(b.west, b.north), Point.fromLngLat(b.west, b.south))
            Feature.fromGeometry(Polygon.fromLngLats(listOf(ring))).apply {
                addStringProperty(ID, region.id)
                addNumberProperty("opacity", if (region.id == highlighted) HIGHLIGHT_OPACITY else OPACITY)
            }
        }
        val color = accent.hex()
        style.addSource(GeoJsonSource(SOURCE, FeatureCollection.fromFeatures(features)))
        style.addInSlot(FillLayer(FILL_LAYER, SOURCE).withProperties(PropertyFactory.fillColor(color), PropertyFactory.fillOpacity(Expression.get("opacity"))), "route")
        style.addInSlot(LineLayer(LINE_LAYER, SOURCE).withProperties(PropertyFactory.lineColor(color), PropertyFactory.lineWidth(2f)), "route")
    }
}

/** The area under a tap, topmost first, in a 48 dp box. */
fun MapCanvasState.offlineAreaAt(screen: PointF): String? = featuresAt(screen, FILL_LAYER).firstOrNull()?.getStringProperty(ID)

private fun Style.removeAreas() {
    removeLayer(LINE_LAYER)
    removeLayer(FILL_LAYER)
    removeSource(SOURCE)
}
