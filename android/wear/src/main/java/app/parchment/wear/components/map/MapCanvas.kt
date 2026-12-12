package app.parchment.wear.components.map

import android.animation.ValueAnimator
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.MaterialTheme
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.RotaryZoom
import app.parchment.lib.map.ScreenPoint
import app.parchment.lib.map.TilePyramid
import app.parchment.lib.map.Viewport
import app.parchment.lib.map.ZoomWord
import app.parchment.lib.map.worldOf
import app.parchment.lib.map.zoomWord
import app.parchment.lib.units.formatDistance
import app.parchment.types.Coordinates
import app.parchment.wear.R
import app.parchment.wear.components.placeIcon
import app.parchment.wear.components.t
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.services.map.TileLoader
import app.parchment.wear.services.map.TileWants
import app.parchment.wear.stores.ImageStore
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import androidx.compose.ui.res.stringResource

/**
 * Exception E7: one `Canvas` drawing the server's raster tiles and 31i's overlays. Interactive, it pans with one
 * finger and coasts, zooms with the crown or bezel and a double-tap, and selects a pin on tap; otherwise it is a
 * still preview for a list row.
 */
@OptIn(FlowPreview::class)
@Composable
fun MapCanvas(
    state: MapCameraState,
    content: MapContent,
    loader: TileLoader,
    fix: MapFix?,
    images: ImageStore,
    metric: Boolean,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    selected: String? = null,
    select: (String?) -> Unit = {},
    offline: Boolean = false,
    /** Touch and hold (31n). */
    longPress: (() -> Unit)? = null,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val style = LocalMapStyle.current
    val manifest by loader.manifest.collectAsState()
    val updates = loader.updates.collectAsState()
    val density = LocalDensity.current
    val view = LocalView.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reduceMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val lowRes = remember { context.packageManager.hasSystemFeature(LOW_RES_ROTARY) }
    val variant = manifest?.let { style.variant(it.variants, dark, imperial = !metric, standard = it.variant(dark)) }
    val scale = manifest?.scaleFor(density.density) ?: 1
    val background = manifest?.background?.get(variant)?.let(::parseCssColor)?.let { Color(it) } ?: MaterialTheme.colorScheme.background
    val unsaved = MaterialTheme.colorScheme.surfaceContainerHigh
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    var fadeClock by remember { mutableLongStateOf(0L) }
    var settledZoom by remember { mutableDoubleStateOf(state.camera.zoom) }
    val icons = HashMap<String?, Painter>()
    content.pins.map { it.kind }.distinct().forEach { kind -> icons[kind] = rememberVectorPainter(placeIcon(kind)) }
    val avatars = remember { mutableStateMapOf<String, ImageBitmap>() }
    LaunchedEffect(content.pins) {
        content.pins.mapNotNull { it.avatarKey }.forEach { key -> images.bitmap(key)?.let { avatars[key] = it.asImageBitmap() } }
    }

    LaunchedEffect(Unit) { loader.loadManifest() }
    // Hiding the app trims every decoded tile; ask again when the map is back on screen.
    LifecycleStartEffect(loader) {
        loader.refresh()
        onStopOrDispose {}
    }
    LaunchedEffect(variant, scale) { variant?.let { loader.use(it, scale) } }
    // A crown or bezel zoom asks for a new level only once it has been still for 150 ms (31i *Tile loading* step 4).
    LaunchedEffect(state) { snapshotFlow { state.camera.zoom }.debounce(ZOOM_SETTLE_MS).collect { settledZoom = it } }
    LaunchedEffect(state, loader) {
        combine(snapshotFlow { Triple(state.camera, settledZoom, state.moving) to state.viewport }, loader.manifest.filterNotNull()) { camera, m -> camera to m }
            .collect { (snapshot, m) ->
                val (camera, zoom, moving) = snapshot.first
                val viewport = snapshot.second ?: return@collect
                if (camera.zoom == UNPLACED_ZOOM) return@collect
                val z = TilePyramid.idealZoom(zoom, m.minZoom, m.maxZoom)
                val visible = TilePyramid.cover(camera, viewport, z).map { it.canonical() }
                val parents = if (z - 1 >= m.minZoom) TilePyramid.cover(camera, viewport, z - 1).map { it.canonical() } else emptyList()
                loader.request(
                    TileWants(
                        order = TilePyramid.fetchOrder(camera, viewport, z, still = !moving, minZoom = m.minZoom),
                        decode = (visible + parents).toSet(),
                        keep = TilePyramid.keep(camera, viewport, z, m.minZoom),
                        camera = camera,
                        z = z,
                    ),
                )
            }
    }
    // New tiles fade in over 150 ms: keep drawing frames until they have.
    LaunchedEffect(updates.value) {
        if (reduceMotion) return@LaunchedEffect
        val start = withFrameMillis { it }
        do {
            val now = withFrameMillis { it }
            fadeClock = now
        } while (now - start < FADE_MS)
    }
    LaunchedEffect(fix, state.following) {
        val here = fix ?: return@LaunchedEffect
        if (!state.following) return@LaunchedEffect
        val at = worldOf(here.lat, here.lng)
        val zoom = state.camera.zoom.takeIf { it != UNPLACED_ZOOM } ?: MapContent.FOCUS_ZOOM
        state.camera = WorldCamera(at.x, at.y, zoom).clamped()
    }

    val rotary = Modifier.rotaryZoom(state, lowRes, reduceMotion, scope, view)
    val gestures = if (!interactive) Modifier else Modifier
        .pointerInput(state, content) {
            detectTapGestures(
                onDoubleTap = { at ->
                    state.following = false
                    scope.launch { state.animateZoom(state.camera.zoom + 1, ScreenPoint(at.x.toDouble(), at.y.toDouble()), if (reduceMotion) 0 else MapCameraState.ZOOM_MS) }
                },
                onTap = { at -> select(pinAt(content.pins, at, state, PIN_HIT_DP.dp.toPx())) },
                onLongPress = longPress?.let { press -> { press() } },
            )
        }
        .pointerInput(state) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                scope.launch { state.stop() }
                val tracker = VelocityTracker()
                tracker.addPosition(down.uptimeMillis, down.position)
                val slop = awaitTouchSlopOrCancellation(down.id) { change, over ->
                    change.consume()
                    state.following = false
                    state.pan(over.x.toDouble(), over.y.toDouble())
                } ?: return@awaitEachGesture
                tracker.addPosition(slop.uptimeMillis, slop.position)
                state.dragging = true
                val released = drag(slop.id) { change ->
                    val delta = change.positionChange()
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    state.pan(delta.x.toDouble(), delta.y.toDouble())
                }
                state.dragging = false
                val velocity = tracker.calculateVelocity()
                scope.launch {
                    if (released && !reduceMotion) state.fling(velocity.x, velocity.y) else state.stop()
                }
            }
        }

    var size by remember { mutableStateOf(IntSize.Zero) }
    Box(modifier.onSizeChanged { size = it }) {
        if (size == IntSize.Zero) return@Box
        val viewport = with(density) { Viewport(size.width.toDouble(), size.height.toDouble(), ((manifest?.tileSize ?: 256).dp.toPx()).toDouble()) }
        SideEffect { state.viewport = viewport }
        LaunchedEffect(viewport) {
            if (state.camera.zoom == UNPLACED_ZOOM) content.initialCamera(viewport, PADDING_DP * density.density.toDouble())?.let { state.camera = it }
        }
        val description = mapDescription(content, selected, settledZoom, fix, state, viewport)
        val zoomIn = stringResource(R.string.watch__map__zoomIn)
        val zoomOut = stringResource(R.string.watch__map__zoomOut)
        Canvas(
            Modifier
                .fillMaxSize()
                .then(if (interactive) rotary else Modifier)
                .then(gestures)
                .semantics {
                    contentDescription = description
                    traversalIndex = 0f
                    if (interactive) customActions = listOf(
                        CustomAccessibilityAction(zoomIn) { scope.launch { state.animateZoom(TilePyramid.idealZoom(state.camera.zoom) + 1.0, durationMs = 0) }; true },
                        CustomAccessibilityAction(zoomOut) { scope.launch { state.animateZoom(TilePyramid.idealZoom(state.camera.zoom) - 1.0, durationMs = 0) }; true },
                    )
                },
        ) {
            val camera = state.camera
            fadeClock
            updates.value
            drawRect(if (offline) unsaved else background)
            drawTiles(camera, viewport, loader::tile, fade = !reduceMotion)
            if (content.route.size > 1) {
                val walked = fix?.let { f -> content.route.indices.minByOrNull { i -> distanceMeters(Coordinates(f.lat, f.lng), Coordinates(content.route[i][1], content.route[i][0])) } } ?: 0
                drawRoute(content.route, camera, viewport, accent, background, if (fix != null && state.following) walked else 0)
            }
            drawTrail(content.trail, camera, viewport, accent)
            drawPins(content.pins, selected, camera, viewport, accent, onAccent, { icons[it.kind]!! }) { pin -> pin.avatarKey?.let { avatars[it] } }
            fix?.let { drawUserDot(it, camera, viewport) }
        }
        if (interactive) PinTargets(content.pins, fix, metric, state, viewport, select)
    }
}

/** Each pin as its own element for TalkBack, nearest first, placed over the pin without recomposing as the map moves. */
@Composable
private fun PinTargets(pins: List<MapPin>, fix: MapFix?, metric: Boolean, state: MapCameraState, viewport: Viewport, select: (String?) -> Unit) {
    val ordered = fix?.let { f -> pins.sortedBy { distanceMeters(Coordinates(f.lat, f.lng), Coordinates(it.lat, it.lng)) } } ?: pins
    ordered.forEachIndexed { index, pin ->
        val label = fix?.let { "${pin.name}, ${formatDistance(distanceMeters(Coordinates(it.lat, it.lng), Coordinates(pin.lat, pin.lng)), metric)}" } ?: pin.name
        Box(
            Modifier
                .offset {
                    val at = state.camera.screenOf(worldOf(pin.lat, pin.lng), viewport)
                    val half = PIN_HIT_DP.dp.roundToPx() / 2
                    IntOffset(at.x.roundToInt() - half, at.y.roundToInt() - half)
                }
                .size(PIN_HIT_DP.dp)
                .clearAndSetSemantics {
                    contentDescription = label
                    traversalIndex = 1f + index
                    onClick { select(pin.id); true }
                },
        )
    }
}

@Composable
private fun mapDescription(content: MapContent, selected: String?, zoom: Double, fix: MapFix?, state: MapCameraState, viewport: Viewport): String {
    val centre = state.camera
    val place = content.pins.firstOrNull { it.id == selected }?.name
        ?: content.pins.minByOrNull { centreDistance(it.lat, it.lng, centre, viewport) }?.takeIf { centreDistance(it.lat, it.lng, centre, viewport) < viewport.widthPx / 4 }?.name
        ?: fix?.takeIf { state.following }?.let { stringResource(R.string.myLocation__title) }
    val word = stringResource(
        when (zoomWord(zoom)) {
            ZoomWord.Street -> R.string.watch__map__a11y__zoom__street
            ZoomWord.Neighbourhood -> R.string.watch__map__a11y__zoom__neighbourhood
            ZoomWord.City -> R.string.watch__map__a11y__zoom__city
            ZoomWord.Region -> R.string.watch__map__a11y__zoom__region
        },
    )
    val map = place?.let { t(R.string.watch__map__a11y__centredOn, "place" to it) } ?: stringResource(R.string.watch__home__map)
    return "$map, $word"
}

private fun centreDistance(lat: Double, lng: Double, camera: WorldCamera, viewport: Viewport): Double {
    val at = camera.screenOf(worldOf(lat, lng), viewport)
    return hypot(at.x - viewport.widthPx / 2, at.y - viewport.heightPx / 2)
}

private fun pinAt(pins: List<MapPin>, at: Offset, state: MapCameraState, hitPx: Float): String? {
    val viewport = state.viewport ?: return null
    return pins.map { it to state.camera.screenOf(worldOf(it.lat, it.lng), viewport) }
        .filter { (_, s) -> hypot(s.x - at.x, s.y - at.y) <= hitPx / 2 }
        .minByOrNull { (_, s) -> hypot(s.x - at.x, s.y - at.y) }?.first?.id
}

/**
 * Crown and bezel zoom (31i *Rotary zoom*): continuous on a high-resolution crown, half a level a detent on a bezel,
 * a tick at each whole level and a stronger one at the ends of the range.
 */
@Composable
private fun Modifier.rotaryZoom(state: MapCameraState, lowRes: Boolean, reduceMotion: Boolean, scope: kotlinx.coroutines.CoroutineScope, view: android.view.View): Modifier {
    val pixelsPerZoom = with(LocalDensity.current) { (LocalContext.current.resources.configuration.screenHeightDp.dp.toPx() * RotaryZoom.SCREENS_PER_ZOOM).toFloat() }
    var target by remember { mutableDoubleStateOf(Double.NaN) }
    return this
        .onRotaryScrollEvent { event ->
            val from = state.camera.zoom
            val delta = RotaryZoom.delta(event.verticalScrollPixels, pixelsPerZoom, lowRes)
            if (delta == 0.0) return@onRotaryScrollEvent true
            if (lowRes) {
                val base = if (target.isNaN() || state.moving.not()) from else target
                target = (base + delta).coerceIn(2.0, 18.0)
                val goal = target
                scope.launch { state.animateZoom(goal, durationMs = if (reduceMotion) 0 else BEZEL_MS) }
                haptics(view, from, goal)
            } else {
                scope.launch { state.stop() }
                state.zoomTo(from + delta)
                haptics(view, from, state.camera.zoom)
            }
            true
        }
        .requestFocusOnHierarchyActive()
        .focusable()
}

private fun haptics(view: android.view.View, from: Double, to: Double) {
    when {
        RotaryZoom.hitEnd(from, to) -> view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        RotaryZoom.levelsCrossed(from, to) > 0 -> view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** A camera that hasn't been placed yet: the first layout frames the content. */
const val UNPLACED_ZOOM = -1.0

private const val LOW_RES_ROTARY = "android.hardware.rotaryencoder.lowres"
private const val ZOOM_SETTLE_MS = 150L
private const val BEZEL_MS = 150
private const val PADDING_DP = 28
