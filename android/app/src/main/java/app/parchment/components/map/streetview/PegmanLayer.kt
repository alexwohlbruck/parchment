package app.parchment.components.map.streetview

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.ensureLayer
import app.parchment.lib.streetview.Pegman
import app.parchment.lib.streetview.pegmanCone
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point
import org.maplibre.geojson.Polygon

// The web's `createPegmanLayers` and `setPegman`: street view's dot and view cone, above everything but the pin.

private const val SOURCE = "pegman"
private const val POSITION = "pegman-position"
private const val FOV = "pegman-fov"
/** Map content kept from the web, as Google's Street View blue. */
private const val PEGMAN_BLUE = "#4285F4"
private val UNDER = listOf("selected-poi")

/** Draws [MapCanvasState.pegman] while street view is open, again after each style load. */
@Composable
internal fun PegmanEffect(state: MapCanvasState) {
    LaunchedEffect(state.loadedStyle, state.pegman == null) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        if (state.pegman == null) return@LaunchedEffect style.removePegman()
        if (style.getSource(SOURCE) == null) style.addSource(GeoJsonSource(SOURCE))
        style.ensureLayer(
            FillLayer(FOV, SOURCE).withProperties(PropertyFactory.fillColor(PEGMAN_BLUE), PropertyFactory.fillOpacity(0.2f))
                .withFilter(Expression.eq(Expression.geometryType(), Expression.literal("Polygon"))),
            UNDER,
        )
        style.ensureLayer(
            CircleLayer(POSITION, SOURCE).withProperties(
                PropertyFactory.circleRadius(6f),
                PropertyFactory.circleColor(PEGMAN_BLUE),
                PropertyFactory.circleStrokeWidth(2f),
                PropertyFactory.circleStrokeColor("#ffffff"),
            ).withFilter(Expression.eq(Expression.geometryType(), Expression.literal("Point"))),
            UNDER,
        )
    }
    LaunchedEffect(state.loadedStyle, state.pegman) {
        val pegman = state.pegman ?: return@LaunchedEffect
        state.loadedStyle?.style?.getSourceAs<GeoJsonSource>(SOURCE)?.setGeoJson(pegmanFeatures(pegman))
    }
}

private fun pegmanFeatures(pegman: Pegman): FeatureCollection {
    val point = Point.fromLngLat(pegman.position.lng, pegman.position.lat)
    val cone = Polygon.fromLngLats(listOf(pegmanCone(pegman).map { Point.fromLngLat(it.lng, it.lat) }))
    return FeatureCollection.fromFeatures(listOf(Feature.fromGeometry(point), Feature.fromGeometry(cone)))
}

private fun Style.removePegman() {
    removeLayer(POSITION)
    removeLayer(FOV)
    removeSource(SOURCE)
}
