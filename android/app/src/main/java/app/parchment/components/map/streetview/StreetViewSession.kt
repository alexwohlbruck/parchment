package app.parchment.components.map.streetview

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.coroutineScope
import androidx.compose.animation.core.CubicBezierEasing
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.api.ApiException
import app.parchment.lib.geo.bearingDeg
import app.parchment.lib.layers.LayerLibrary
import app.parchment.lib.streetview.CameraType
import app.parchment.lib.streetview.STREET_LEVEL_ZOOM
import app.parchment.lib.streetview.STREET_VIEW_LAYER
import app.parchment.lib.streetview.StreetOpenRequest
import app.parchment.lib.streetview.StreetView
import app.parchment.lib.streetview.autoEnablesCoverage
import app.parchment.lib.streetview.replacesRoute
import app.parchment.lib.streetview.streetMapZoom
import app.parchment.lib.streetview.verticalFov
import app.parchment.lib.streetview.zoomForFov
import app.parchment.router.AppNavigator
import app.parchment.router.Route
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.types.Coordinates
import android.graphics.PointF
import android.graphics.RectF
import kotlinx.serialization.json.JsonPrimitive
import org.maplibre.geojson.Point
import app.parchment.services.streetview.MapillaryGraph
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

// The web's StreetView.vue lifecycle, `Map.vue`'s auto-enable of the coverage, and the `click:mapillary-image` open.

private const val TAG = "StreetView"
private const val MOVE_MS = 350
private const val MOVE_REDUCED_MS = 200
private const val GROW_MS = 450
/** Frames to let the street route's first, heaviest compositions pass before the grow starts, so it doesn't skip. */
private const val SETTLE_FRAMES = 3
private const val SHRINK_MS = 300
private const val MAP_TO_INSET_MS = 250
private val EMPHASIZED_ACCELERATE = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
/** Moving narrows the old image's field of view by this much as the new one fades in. */
private const val MOVE_NARROWING = 0.85
/** The original only loads past this zoom, and at most this wide. */
private const val ORIGINAL_ZOOM = 1.0
private const val MAX_ORIGINAL_PX = 8192
/** The photo dots' template, whose style layer id comes from the server's configuration. */
private const val PHOTO_DOTS_TEMPLATE = "default:mapillary-image"
private const val DOT_HIT_BOX_DP = 44f
private const val INTEGRATIONS_WAIT_MS = 8_000L

/** The photo dot under a tap as an open request, from the feature's own `id` and point. */
private fun MapCanvasState.photoDotAt(at: PointF, layerId: String): StreetOpenRequest? {
    val map = map ?: return null
    if (map.style?.getLayer(layerId) == null) return null
    val half = DOT_HIT_BOX_DP * density / 2
    val feature = map.queryRenderedFeatures(RectF(at.x - half, at.y - half, at.x + half, at.y + half), layerId).firstOrNull() ?: return null
    val point = feature.geometry() as? Point ?: return null
    val id = feature.getProperty("id")?.takeUnless { it.isJsonNull }?.asString ?: return null
    return StreetOpenRequest(id, Coordinates(point.latitude(), point.longitude()))
}

/** The Street imagery layers and the group holding them. */
private fun LayerLibrary.streetLayers() = layers.filter { it.type == STREET_VIEW_LAYER }

/** Whether any Street imagery layer is on. */
internal fun LayerLibrary.coverageVisible() = streetLayers().any { it.visible }

/** Whether the server has Mapillary configured at all. */
internal fun LayerLibrary.hasCoverage() = streetLayers().isNotEmpty()

/** Turns every Street imagery layer and their group on or off (`toggleStreetViewLayers`). */
internal fun setCoverage(library: LayerLibrary, setGroup: (String, Boolean) -> Unit, setLayer: (String, Boolean) -> Unit, on: Boolean) {
    val layers = library.streetLayers()
    layers.forEach { setLayer(it.id, on) }
    layers.mapNotNull { it.groupId }.distinct().forEach { setGroup(it, on) }
}

/** Grows the imagery from the peek and then sends the map into the inset; from anywhere else, both at once. */
private suspend fun enterStreetView(state: StreetViewState, reduced: Boolean) = coroutineScope {
    if (reduced) state.origin = null
    if (state.origin != null) {
        repeat(SETTLE_FRAMES) { withFrameNanos { } }
        state.enter.animateTo(1f, tween(GROW_MS, easing = FastOutSlowInEasing))
        state.mapEnter.animateTo(1f, tween(MAP_TO_INSET_MS))
    } else {
        val spec = tween<Float>(if (reduced) MOVE_REDUCED_MS else 300)
        launch { state.mapEnter.animateTo(1f, spec) }
        state.enter.animateTo(1f, spec)
    }
}

/** Closing reverses [enterStreetView]: the map fills the screen again before the imagery shrinks back into the peek. */
internal suspend fun leaveStreetView(state: StreetViewState, reduced: Boolean) = coroutineScope {
    if (state.origin != null && !reduced) {
        state.mapEnter.animateTo(0f, tween(MAP_TO_INSET_MS))
        state.enter.animateTo(0f, tween(SHRINK_MS, easing = EMPHASIZED_ACCELERATE))
    } else {
        val spec = tween<Float>(if (reduced) 150 else 250)
        launch { state.mapEnter.animateTo(0f, spec) }
        state.enter.animateTo(0f, spec)
    }
}

/** Opens street view on a request: flies the map there and pushes `/street/<id>`, or replaces it when already open. */
@Composable
fun rememberOpenStreetView(): (StreetOpenRequest) -> Unit {
    val state = LocalStreetView.current
    val canvas = LocalMapCanvasState.current
    val navigator = LocalAppNavigator.current
    return remember(state, canvas, navigator) { { request -> openStreetView(state, canvas, navigator, request) } }
}

private fun openStreetView(state: StreetViewState, canvas: MapCanvasState, navigator: AppNavigator, request: StreetOpenRequest) {
    state.target = request.target
    canvas.flyTo(request.position, streetMapZoom(canvas.zoom ?: STREET_LEVEL_ZOOM, opening = true))
    val route = Route.Street(request.imageId)
    if (replacesRoute(navigator.current is Route.Street)) navigator.replace(route) else navigator.navigate(route)
}

/**
 * Loads the image the route names into [state], with its sequence, neighbours and sharper textures, keeps the map's
 * pegman and the inset on it, and turns the coverage on while street view is open if it was off.
 */
@Composable
fun StreetViewSession(state: StreetViewState, canvas: MapCanvasState, navigator: AppNavigator) {
    val container = LocalAppContainer.current
    val graph = container.mapillaryGraph
    val layers = container.layersStore
    val library by layers.library.collectAsStateWithLifecycle()
    val currentLibrary by rememberUpdatedState(library)
    val reduced = rememberReduceMotion()
    val scope = rememberCoroutineScope()
    val id = (navigator.current as? Route.Street)?.id
    val open = id != null
    DisposableEffect(state, navigator) {
        state.moveTo = { next -> navigator.replace(Route.Street(next)) }
        onDispose { state.moveTo = null }
    }

    LaunchedEffect(open) {
        if (open) {
            canvas.photoDotsOnly = true
            launch { enterStreetView(state, reduced) }
            val library = withTimeoutOrNull(INTEGRATIONS_WAIT_MS) { layers.library.first { it.hasCoverage() } } ?: currentLibrary
            state.autoEnabledCoverage = autoEnablesCoverage(library.coverageVisible())
            if (state.autoEnabledCoverage) setCoverage(library, layers::setGroupVisible, layers::setLayerVisible, true)
        } else {
            canvas.photoDotsOnly = false
            canvas.pegman = null
            if (state.autoEnabledCoverage) setCoverage(currentLibrary, layers::setGroupVisible, layers::setLayerVisible, false)
            state.autoEnabledCoverage = false
            state.enter.snapTo(0f)
            state.mapEnter.snapTo(0f)
            state.swapProgress.snapTo(0f)
            state.reset()
        }
    }

    LaunchedEffect(id, state.attempt) {
        id ?: return@LaunchedEffect
        if (id == state.current?.image?.id) return@LaunchedEffect
        state.imageId = id
        state.loading = true
        val first = state.current == null
        try {
            // A deep link can open before the server's integrations, and with them the token, have loaded.
            withTimeoutOrNull(INTEGRATIONS_WAIT_MS) { layers.library.first { it.hasCoverage() } }
            val image = graph.image(id)
            val position = image.position ?: throw ApiException(404)
            val loaded = LoadedImage(image, position)
            val renderer = snapshotFlow { state.renderer }.filterNotNull().first()
            renderer.awaitReady()
            val url = image.thumb1024 ?: image.thumb2048 ?: throw ApiException(404)
            renderer.load("$id@1", decode(graph.bytes(url), renderer.maxTextureSize))
            val previous = state.current?.let { it to (state.texture ?: "") }
            val target = state.target.takeIf { first }
            val next = when {
                target != null && loaded.model.type == CameraType.Spherical -> StreetView(bearingDeg(position, target), 0.0, 0.0)
                first -> StreetView(image.heading, 0.0, 0.0)
                loaded.model.type == CameraType.Spherical -> state.view
                else -> StreetView(loaded.ownHeading, 0.0, 0.0)
            }
            val leavingView = state.view
            state.failure = null
            state.current = loaded
            state.texture = "$id@1"
            state.view = state.clamp(next)
            canvas.jumpTo(position, streetMapZoom(canvas.zoom ?: STREET_LEVEL_ZOOM, opening = first))
            state.loading = false
            if (previous != null) {
                state.leaving = previous
                state.leavingView = leavingView
                val narrowed = zoomForFov(verticalFov(leavingView.zoom) * MOVE_NARROWING)
                animate(0f, 1f, animationSpec = tween(if (reduced) MOVE_REDUCED_MS else MOVE_MS, easing = LinearEasing)) { t, _ ->
                    state.transition = t
                    if (!reduced) state.leavingView = leavingView.copy(zoom = leavingView.zoom + (narrowed - leavingView.zoom) * t)
                }
                state.leaving = null
                state.leavingView = null
            }
            image.thumb2048?.let { url2048 ->
                renderer.load("$id@2", decode(graph.bytes(url2048), renderer.maxTextureSize))
                if (state.current?.image?.id == id) state.texture = "$id@2"
            }
            renderer.retain(setOf("$id@1", "$id@2"))
            scope.launch { loadSurroundings(state, graph, loaded) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "image $id: $e")
            state.loading = false
            if (state.current == null) state.failure = if (e is ApiException || e is IllegalArgumentException) StreetFailure.Unavailable else StreetFailure.Offline
            else if (state.imageId == id) navigator.replace(Route.Street(state.current!!.image.id))
        }
    }

    val zoomedIn = state.view.zoom > ORIGINAL_ZOOM
    val shownId = state.current?.image?.id
    LaunchedEffect(shownId, zoomedIn) {
        val image = state.current?.image?.takeIf { zoomedIn } ?: return@LaunchedEffect
        val url = image.thumbOriginal ?: return@LaunchedEffect
        val renderer = state.renderer ?: return@LaunchedEffect
        try {
            renderer.load("${image.id}@0", decode(graph.bytes(url), minOf(renderer.maxTextureSize, MAX_ORIGINAL_PX)))
            if (state.current?.image?.id == image.id) state.texture = "${image.id}@0"
        } catch (e: CancellationException) {
            throw e
        } catch (e: IOException) {
            Log.w(TAG, "original ${image.id}: $e")
        }
    }

    LaunchedEffect(open) {
        if (open) snapshotFlow { state.pegman }.collect { canvas.pegman = it }
    }

    val dots = library.layer(PHOTO_DOTS_TEMPLATE)?.configuration?.get("id")?.let { (it as? JsonPrimitive)?.content }
    DisposableEffect(canvas, dots) {
        canvas.onPhotoDotTap = dots?.let { layerId ->
            { at -> canvas.photoDotAt(at, layerId)?.also { openStreetView(state, canvas, navigator, it) } != null }
        }
        onDispose { canvas.onPhotoDotTap = null }
    }
}

/** The sequence for stepping, the spatial neighbours for tap to move, and the next and previous images prefetched. */
private suspend fun loadSurroundings(state: StreetViewState, graph: MapillaryGraph, loaded: LoadedImage) {
    val id = loaded.image.id
    try {
        state.neighbours = graph.neighbours(loaded.position)
        val sequence = loaded.image.sequence?.let { graph.sequence(it) }
        if (state.current?.image?.id != id) return
        state.sequence = sequence
        val index = sequence?.indexOf(id) ?: -1
        val renderer = state.renderer ?: return
        val adjacent = listOfNotNull(sequence?.getOrNull(index + 1), sequence?.getOrNull(index - 1).takeIf { index > 0 })
        for (next in adjacent) {
            val image = graph.image(next)
            image.thumb1024?.let { renderer.load("$next@1", decode(graph.bytes(it), renderer.maxTextureSize)) }
        }
        renderer.retain(setOfNotNull("$id@1", "$id@2", "$id@0".takeIf { state.texture == it }) + adjacent.map { "$it@1" })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "surroundings of $id: $e")
    }
}

/** Decodes image bytes no wider than [maxWidth], halving at decode as `inSampleSize` does. */
private suspend fun decode(bytes: ByteArray, maxWidth: Int): Bitmap = withContext(Dispatchers.Default) {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / sample > maxWidth) sample *= 2
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        ?: throw IllegalArgumentException("Undecodable image")
}
