package app.parchment.components.map

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import app.parchment.lib.directions.getSegmentCaseColor
import app.parchment.lib.directions.getSegmentColor
import app.parchment.lib.guidance.DeckProfile
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.RouteSpan
import app.parchment.lib.guidance.bridgeSpans
import app.parchment.lib.guidance.deckProfile
import app.parchment.lib.guidance.drawnLine
import app.parchment.lib.guidance.drawnOffsetMeters
import app.parchment.lib.guidance.segmentAt
import app.parchment.lib.guidance.travelModeAt
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.DeckRoute
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import kotlin.math.atan2

// The web's deck-lift.service.ts and the deck half of useGuidanceRouteLine: the guided route laid over 3D bridge decks,
// and how far above the ground it runs there for the puck.

private const val DECK_ROUTE = "guidance"
private const val REBUILD_DELAY_MS = 400L

/** Lays [MapCanvasState.guidance] over the decks and keeps its deck profile, rebuilt as decks load. */
@Composable
internal fun GuidanceDeckEffect(state: MapCanvasState, mapView: MapView) {
    val map = state.map
    val route = state.guidance?.route
    DisposableEffect(map, mapView, route) {
        if (map == null || route == null) return@DisposableEffect onDispose {}
        val handler = Handler(Looper.getMainLooper())
        var pending = false
        val rebuild = Runnable {
            pending = false
            state.deckProfile = sampleDecks(map, route)
        }
        val decksChanged = MapView.OnDecksChangedListener {
            if (!pending) {
                pending = true
                handler.postDelayed(rebuild, REBUILD_DELAY_MS)
            }
        }
        val laid = MapView.OnDeckRouteLaidListener { id, spans ->
            if (id == DECK_ROUTE) state.deckHidden = spans.toList().chunked(2).map { RouteSpan(it[0], it[1]) }
        }
        rebuild.run()
        mapView.addOnDecksChangedListener(decksChanged)
        mapView.addOnDeckRouteLaidListener(laid)
        map.setDeckRoute(DECK_ROUTE, deckRoute(route))
        onDispose {
            handler.removeCallbacks(rebuild)
            mapView.removeOnDecksChangedListener(decksChanged)
            mapView.removeOnDeckRouteLaidListener(laid)
            map.setDeckRoute(DECK_ROUTE, null)
            map.resetDeckRouteColors()
            state.deckProfile = null
            state.deckHidden = emptyList()
        }
    }
    val drawing = state.guidance
    LaunchedEffect(map, drawing) {
        if (map == null || drawing == null) return@LaunchedEffect
        val r = drawing.route
        val segment = segmentAt(r, drawing.travelled)
        val mode = segment?.mode ?: travelModeAt(r, drawing.travelled)
        map.setDeckRouteColors(parseColor(getSegmentColor(mode, segment?.lineColor)), parseColor(getSegmentCaseColor(mode, segment?.lineColor)))
        map.setDeckRouteTravelled(drawing.travelled)
    }
}

private fun deckRoute(route: NavRoute): DeckRoute {
    val line = drawnLine(route)
    return DeckRoute(line.points.map { LatLng(it.lat, it.lng) })
        .withDistances(line.cumulative.copyOf())
        .withOffset(drawnOffsetMeters(route))
        .withRidingSpans(bridgeSpans(route).flatMap { listOf(it.start, it.end) }.toDoubleArray())
}

private fun sampleDecks(map: MapLibreMap, route: NavRoute): DeckProfile = deckProfile(
    route,
    deckAt = { p, along -> map.deckStandOn(LatLng(p.lat, p.lng), along?.let { (x, y) -> (Math.toDegrees(atan2(x, -y)) + 360) % 360 } ?: -1.0) },
    groundAt = { p -> map.getTerrainElevation(LatLng(p.lat, p.lng)) },
)

private fun parseColor(css: String): Int = android.graphics.Color.parseColor(css)
