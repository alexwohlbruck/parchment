package app.parchment.wear.components.map

import android.animation.ValueAnimator
import android.graphics.RectF
import android.text.Html
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.rotary.onRotaryScrollEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.traversalIndex
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.wear.compose.foundation.SwipeToDismissBoxDefaults
import androidx.wear.compose.foundation.requestFocusOnHierarchyActive
import androidx.wear.compose.material3.MaterialTheme
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.map.RotaryZoom
import app.parchment.lib.map.Viewport
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.ZoomRange
import app.parchment.lib.map.ZoomWord
import app.parchment.lib.map.zoomWord
import app.parchment.lib.power.PowerSaver
import app.parchment.lib.power.mapRenderBudget
import app.parchment.lib.units.formatDistance
import app.parchment.types.Coordinates
import app.parchment.wear.R
import app.parchment.wear.components.placeIcon
import app.parchment.wear.components.t
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.stores.ImageStore
import app.parchment.wear.lib.guidance.GuideCamera
import kotlin.math.roundToInt
import org.maplibre.android.MapLibre
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style

/**
 * The watch's map (31i): our engine drawing `watch-mono` under the Extreme battery saver's budget, always. It draws at
 * one pixel per point into a smaller surface scaled up to the screen, caps itself at 30 fps, has no anti-aliasing,
 * and draws nothing while still. Interactive, it pans and coasts under a finger, zooms with the crown or bezel and a
 * double-tap, and selects a pin on tap; otherwise it is a still preview for a list row.
 */
@Composable
fun MapCanvas(
    state: MapCameraState,
    content: MapContent,
    /** The style's JSON; null until it is ready. */
    style: String?,
    fix: MapFix?,
    images: ImageStore,
    metric: Boolean,
    modifier: Modifier = Modifier,
    interactive: Boolean = true,
    selected: String? = null,
    select: (String?) -> Unit = {},
    /** Touch and hold (31n). */
    longPress: (() -> Unit)? = null,
    /** Guidance's camera: while following, the map turns and glides with it instead of centring on [fix]. */
    guide: GuideCamera? = null,
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val budget = remember { mapRenderBudget(PowerSaver.Extreme) }
    val ratio = minOf(density.density, budget.maxPixelRatio)
    val upscale = density.density / ratio
    val reduceMotion = remember { !ValueAnimator.areAnimatorsEnabled() }
    val lowRes = remember { context.packageManager.hasSystemFeature(LOW_RES_ROTARY) }
    val accent = MaterialTheme.colorScheme.primary
    val onAccent = MaterialTheme.colorScheme.onPrimary
    val currentSelect by rememberUpdatedState(select)
    val currentLongPress by rememberUpdatedState(longPress)

    if (WatchRessel(state, content, fix, images, metric, modifier, interactive, selected, select, longPress, guide)) return

    val mapView = remember {
        val options = MapLibreMapOptions.createFromAttributes(context)
            .pixelRatio(ratio)
            .textureMode(true)
            .antialiasingSampleCount(if (budget.antialias) ANTIALIAS_SAMPLES else 0)
            .foregroundLoadColor(BACKGROUND.toArgb())
        MapLibre.getInstance(context)
        MapView(context, options).apply {
            onCreate(null)
            setMaximumFps(budget.maxFps)
        }
    }
    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) mapView.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) mapView.onStop()
            state.map = null
            mapView.onDestroy()
        }
    }

    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    LaunchedEffect(mapView) {
        mapView.getMapAsync { engine ->
            engine.setRenderQuality(MapLibreMap.RENDER_QUALITY_BATTERY)
            engine.setMinZoomPreference(ZoomRange.DEFAULT.min - ENGINE_ZOOM_OFFSET)
            engine.setMaxZoomPreference(ZoomRange.DEFAULT.max - ENGINE_ZOOM_OFFSET)
            engine.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                isLogoEnabled = false
                isAttributionEnabled = false
                isCompassEnabled = false
                isFlingVelocityAnimationEnabled = !reduceMotion
                if (!interactive) setAllGesturesEnabled(false)
            }
            engine.addOnCameraMoveStartedListener { reason -> if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) state.following = false }
            engine.addOnCameraIdleListener { state.settled() }
            engine.addOnMapClickListener { tapped ->
                val point = engine.projection.toScreenLocation(tapped)
                val half = PIN_HIT_DP / 2f * ratio
                val hit = engine.queryRenderedFeatures(RectF(point.x - half, point.y - half, point.x + half, point.y + half), MapOverlays.PINS)
                    .firstOrNull()?.getStringProperty(MapOverlays.ID)
                currentSelect(hit)
                hit != null
            }
            engine.addOnMapLongClickListener { currentLongPress?.invoke() != null }
            state.map = engine
            map = engine
        }
    }

    var overlays by remember { mutableStateOf<MapOverlays?>(null) }
    LaunchedEffect(map, style) {
        val engine = map ?: return@LaunchedEffect
        val json = style ?: return@LaunchedEffect
        overlays = null
        engine.setStyle(Style.Builder().fromJson(json)) { loaded ->
            overlays = MapOverlays(loaded, ratio).also { it.install(accent, BACKGROUND) }
            state.credits = loaded.sources.mapNotNull { it.attribution }.flatMap(::creditLines).distinct()
        }
    }

    val icons = HashMap<String?, Painter>()
    content.pins.map { it.kind }.distinct().forEach { kind -> icons[kind] = rememberVectorPainter(placeIcon(kind)) }
    LaunchedEffect(overlays, content.pins, selected) {
        val drawn = overlays ?: return@LaunchedEffect
        val avatars = content.pins.mapNotNull { pin -> pin.avatarKey?.let { key -> images.bitmap(key)?.let { key to it } } }.toMap()
        drawn.pins(content.pins, selected) { pin ->
            val picture = pin.avatarKey?.let(avatars::get)
            val name = picture?.let { "avatar-${pin.avatarKey}" } ?: "pin-${pin.kind}-${pin.colour}"
            name to { MapOverlays.pinBitmap(ratio, MapOverlays.pinColour(pin, accent), onAccent, icons[pin.kind], picture) }
        }
    }
    val dot = guide?.let { MapFix(it.lat, it.lng, headingDeg = it.heading?.toFloat()) } ?: fix
    LaunchedEffect(overlays, content.route, dot, state.following) {
        val drawn = overlays ?: return@LaunchedEffect
        val walked = dot?.takeIf { state.following || guide != null }?.let { f ->
            content.route.indices.minByOrNull { i -> distanceMeters(Coordinates(f.lat, f.lng), Coordinates(content.route[i][1], content.route[i][0])) }
        } ?: 0
        drawn.route(content.route, walked)
    }
    LaunchedEffect(overlays, content.trail) { overlays?.trail(content.trail) }
    LaunchedEffect(overlays, dot) { overlays?.user(dot) }
    var guided by remember { mutableStateOf(false) }
    LaunchedEffect(guide, state.following, map) {
        val camera = guide ?: return@LaunchedEffect
        val engine = map ?: return@LaunchedEffect
        if (!state.following) return@LaunchedEffect
        state.guideTo(camera, mapView.height.toDouble(), if (guided && !reduceMotion) GUIDE_GLIDE_MS else 0)
        guided = true
        engine.triggerRepaint()
    }
    LaunchedEffect(fix, state.following, map) {
        val here = fix ?: return@LaunchedEffect
        if (!state.following || map == null || guide != null) return@LaunchedEffect
        val zoom = if (state.placed) state.zoom else MapContent.FOCUS_ZOOM
        state.moveTo(WorldCamera.centredOn(here.lat, here.lng, zoom))
    }

    val rotary = Modifier.rotaryZoom(state, lowRes, reduceMotion, view)
    BoxWithConstraints(modifier) {
        val widthPx = constraints.maxWidth
        val heightPx = constraints.maxHeight
        val viewport = with(density) { Viewport(widthPx.toDouble(), heightPx.toDouble(), TILE_DP.dp.toPx().toDouble()) }
        LaunchedEffect(viewport) {
            state.viewport = viewport
            if (!state.placed) content.initialCamera(viewport, PADDING_DP * density.density.toDouble())?.let { state.moveTo(it) }
        }
        val description = mapDescription(content, selected, fix, state, viewport)
        val zoomIn = stringResource(R.string.watch__map__zoomIn)
        val zoomOut = stringResource(R.string.watch__map__zoomOut)
        // The engine draws into a view a 1/upscale the size, scaled up by its parent, which maps touches back.
        AndroidView(
            factory = {
                MapFrame(it, edgePx = if (interactive) with(density) { SwipeToDismissBoxDefaults.EdgeWidth.toPx() } else Float.MAX_VALUE).apply {
                    // TalkBack reads the semantics below, not the engine's own description.
                    importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
                    addView(mapView)
                }
            },
            update = {
                mapView.layoutParams = FrameLayout.LayoutParams((widthPx / upscale).roundToInt(), (heightPx / upscale).roundToInt())
                mapView.pivotX = 0f
                mapView.pivotY = 0f
                mapView.scaleX = upscale
                mapView.scaleY = upscale
            },
            modifier = Modifier
                .matchParentSize()
                .then(if (interactive) rotary else Modifier)
                .semantics {
                    contentDescription = description
                    traversalIndex = 0f
                    if (interactive) customActions = listOf(
                        CustomAccessibilityAction(zoomIn) { state.zoomTo(state.zoom.roundToInt() + 1.0); true },
                        CustomAccessibilityAction(zoomOut) { state.zoomTo(state.zoom.roundToInt() - 1.0); true },
                    )
                },
        )
        // A preview's taps belong to the card around it, so the engine never sees them.
        if (!interactive) Box(Modifier.matchParentSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } })
        if (interactive) PinTargets(content.pins, fix, metric, map, upscale, select)
    }
}

/**
 * Holds the engine's view. A touch that starts away from the left edge belongs to the map, so the screen's
 * swipe-to-dismiss never takes it over mid-pan; one from the edge is left to go back.
 */
internal class MapFrame(context: android.content.Context, private val edgePx: Float) : FrameLayout(context) {
    override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
        if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN && event.x > edgePx) parent?.requestDisallowInterceptTouchEvent(true)
        return super.dispatchTouchEvent(event)
    }
}

/** Each pin as its own element for TalkBack, nearest first, placed over the pin where the map last came to rest. */
@Composable
private fun PinTargets(pins: List<MapPin>, fix: MapFix?, metric: Boolean, map: MapLibreMap?, upscale: Float, select: (String?) -> Unit) {
    map ?: return
    val ordered = fix?.let { f -> pins.sortedBy { distanceMeters(Coordinates(f.lat, f.lng), Coordinates(it.lat, it.lng)) } } ?: pins
    ordered.forEachIndexed { index, pin ->
        val label = fix?.let { "${pin.name}, ${formatDistance(distanceMeters(Coordinates(it.lat, it.lng), Coordinates(pin.lat, pin.lng)), metric)}" } ?: pin.name
        Box(
            Modifier
                .offset {
                    val at = map.projection.toScreenLocation(LatLng(pin.lat, pin.lng))
                    val half = MapOverlays.PIN_HIT_DP.dp.roundToPx() / 2
                    IntOffset((at.x * upscale).roundToInt() - half, (at.y * upscale).roundToInt() - half)
                }
                .size(MapOverlays.PIN_HIT_DP.dp)
                .clearAndSetSemantics {
                    contentDescription = label
                    traversalIndex = 1f + index
                    onClick { select(pin.id); true }
                },
        )
    }
}

@Composable
internal fun mapDescription(content: MapContent, selected: String?, fix: MapFix?, state: MapCameraState, viewport: Viewport): String {
    val centre = state.camera
    val place = content.pins.firstOrNull { it.id == selected }?.name
        ?: content.pins.minByOrNull { centreDistance(it, centre, viewport) }?.takeIf { centreDistance(it, centre, viewport) < viewport.widthPx / 4 }?.name
        ?: fix?.takeIf { state.following }?.let { stringResource(R.string.myLocation__title) }
    val word = stringResource(
        when (zoomWord(centre.zoom)) {
            ZoomWord.Street -> R.string.watch__map__a11y__zoom__street
            ZoomWord.Neighbourhood -> R.string.watch__map__a11y__zoom__neighbourhood
            ZoomWord.City -> R.string.watch__map__a11y__zoom__city
            ZoomWord.Region -> R.string.watch__map__a11y__zoom__region
        },
    )
    val map = place?.let { t(R.string.watch__map__a11y__centredOn, "place" to it) } ?: stringResource(R.string.watch__home__map)
    return "$map, $word"
}

private fun centreDistance(pin: MapPin, camera: WorldCamera, viewport: Viewport): Double {
    val at = camera.screenOf(app.parchment.lib.map.worldOf(pin.lat, pin.lng), viewport)
    return kotlin.math.hypot(at.x - viewport.widthPx / 2, at.y - viewport.heightPx / 2)
}

/** A source's HTML attribution as one line per credit. */
private fun creditLines(html: String): List<String> =
    Html.fromHtml(html, Html.FROM_HTML_MODE_COMPACT).toString().split(CREDIT_SPLIT).map { it.trim() }.filter { it.isNotEmpty() }

/**
 * Crown and bezel zoom (31i *Rotary zoom*): continuous on a high-resolution crown, half a level a detent on a bezel,
 * a tick at each whole level and a stronger one at the ends of the range.
 */
@Composable
internal fun Modifier.rotaryZoom(state: MapCameraState, lowRes: Boolean, reduceMotion: Boolean, view: View): Modifier {
    val pixelsPerZoom = with(LocalDensity.current) { (LocalContext.current.resources.configuration.screenHeightDp.dp.toPx() * RotaryZoom.SCREENS_PER_ZOOM).toFloat() }
    var target by remember { mutableDoubleStateOf(Double.NaN) }
    return this
        .onRotaryScrollEvent { event ->
            val from = state.zoom
            val delta = RotaryZoom.delta(event.verticalScrollPixels, pixelsPerZoom, lowRes)
            if (delta == 0.0) return@onRotaryScrollEvent true
            val to = if (lowRes) {
                val base = if (target.isNaN() || kotlin.math.abs(target - from) > 0.5) from else target
                (base + delta).also { target = it }
            } else from + delta
            val goal = to.coerceIn(ZoomRange.DEFAULT.min, ZoomRange.DEFAULT.max)
            state.zoomTo(goal, durationMs = if (lowRes && !reduceMotion) BEZEL_MS else 0)
            haptics(view, from, goal)
            true
        }
        .requestFocusOnHierarchyActive()
        .focusable()
}

private fun haptics(view: View, from: Double, to: Double) {
    when {
        RotaryZoom.hitEnd(from, to) -> view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_FREQUENT_TICK)
        RotaryZoom.levelsCrossed(from, to) > 0 -> view.performHapticFeedback(HapticFeedbackConstants.SEGMENT_TICK)
    }
}

/** `watch-mono`'s ground, and the casing around the route. */
private val BACKGROUND = Color.Black
private val CREDIT_SPLIT = Regex("(?=©)")
internal const val LOW_RES_ROTARY = "android.hardware.rotaryencoder.lowres"
private const val ANTIALIAS_SAMPLES = 4
private const val BEZEL_MS = 150
/** Guidance moves once a second; each glide lasts about as long, so the map moves without stopping. */
private const val GUIDE_GLIDE_MS = 950
private const val PADDING_DP = 28
private const val TILE_DP = 256
private const val PIN_HIT_DP = MapOverlays.PIN_HIT_DP
