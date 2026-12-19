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
        val decks = GuidanceDeckRoute(map, mapView, route, onProfile = { state.deckProfile = it }, onHidden = { state.deckHidden = it })
        onDispose { decks.remove() }
    }
    val drawing = state.guidance
    LaunchedEffect(map, drawing) {
        if (map == null || drawing == null) return@LaunchedEffect
        map.paintDeckRoute(drawing)
    }
}

/** A guided route laid over one map's decks: [onProfile] gets its height over the ground, [onHidden] the stretches the decks draw. */
internal class GuidanceDeckRoute(
    private val map: MapLibreMap,
    private val mapView: MapView,
    route: NavRoute,
    private val onProfile: (DeckProfile?) -> Unit,
    private val onHidden: (List<RouteSpan>) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var pending = false
    private val rebuild = Runnable {
        pending = false
        onProfile(sampleDecks(map, route))
    }
    private val decksChanged = MapView.OnDecksChangedListener {
        if (!pending) {
            pending = true
            handler.postDelayed(rebuild, REBUILD_DELAY_MS)
        }
    }
    private val laid = MapView.OnDeckRouteLaidListener { id, spans ->
        if (id == DECK_ROUTE) onHidden(spans.toList().chunked(2).map { RouteSpan(it[0], it[1]) })
    }

    init {
        rebuild.run()
        mapView.addOnDecksChangedListener(decksChanged)
        mapView.addOnDeckRouteLaidListener(laid)
        map.setDeckRoute(DECK_ROUTE, deckRoute(route))
    }

    fun remove() {
        handler.removeCallbacks(rebuild)
        mapView.removeOnDecksChangedListener(decksChanged)
        mapView.removeOnDeckRouteLaidListener(laid)
        map.setDeckRoute(DECK_ROUTE, null)
        map.resetDeckRouteColors()
        onProfile(null)
        onHidden(emptyList())
    }
}

/** Colours the deck route by the segment being travelled and greys what's behind. */
internal fun MapLibreMap.paintDeckRoute(drawing: GuidanceDrawing) {
    val route = drawing.route
    val segment = segmentAt(route, drawing.travelled)
    val mode = segment?.mode ?: travelModeAt(route, drawing.travelled)
    setDeckRouteColors(parseColor(getSegmentColor(mode, segment?.lineColor)), parseColor(getSegmentCaseColor(mode, segment?.lineColor)))
    setDeckRouteTravelled(drawing.travelled)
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
