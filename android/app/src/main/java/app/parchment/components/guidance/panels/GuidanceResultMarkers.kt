package app.parchment.components.guidance.panels

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import app.parchment.router.LocalMapCanvasState
import app.parchment.types.Place

/**
 * The web's `useResultMarkers`: what a guidance panel found, drawn with the search results' badges while the panel
 * shows. Tapping a badge picks its place by id.
 */
@Composable
fun GuidanceResultMarkers(places: List<Place>, onPick: (String) -> Unit) {
    val canvas = LocalMapCanvasState.current
    val pick by rememberUpdatedState(onPick)
    DisposableEffect(canvas, places) {
        val shown = canvas.searchResults
        val tap = canvas.onSearchResultTap
        canvas.searchResults = places.ifEmpty { null }
        canvas.onSearchResultTap = { id -> pick(id) }
        onDispose {
            canvas.searchResults = shown
            canvas.onSearchResultTap = tap
        }
    }
}
