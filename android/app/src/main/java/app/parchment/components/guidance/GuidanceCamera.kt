package app.parchment.components.guidance

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.guidance.BearingMode
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.CameraState
import app.parchment.lib.guidance.GuidanceCameraState
import app.parchment.lib.guidance.GuidanceFollowCamera
import app.parchment.lib.guidance.shownAt
import app.parchment.lib.guidance.onDivider
import app.parchment.lib.guidance.NavPowerBudget
import app.parchment.lib.guidance.drawnVehicle
import app.parchment.lib.guidance.vehicleChoice
import app.parchment.lib.guidance.navCameraMode
import app.parchment.lib.guidance.navPowerBudget
import app.parchment.lib.guidance.previewOverview
import app.parchment.lib.guidance.travelModeAt
import app.parchment.stores.guidance.GuidanceStore
import kotlinx.coroutines.flow.drop
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private const val OVERVIEW_FIT_MS = 900
private const val ARRIVAL_FLY_MS = 1500

/** What the battery saver in force lets navigation spend on drawing. */
@Composable
fun rememberPowerBudget(): NavPowerBudget {
    val saver by LocalAppContainer.current.powerStore.saver.collectAsStateWithLifecycle()
    return remember(saver) { navPowerBudget(saver) }
}

/** Where the unobstructed map sits on screen, in pixels, and the density for the framing's dp-based maths. */
data class GuidanceViewport(val top: Float, val bottom: Float, val density: Float)

/**
 * The web's `useGuidanceCamera`: each frame, samples the engine, places the puck, and while following springs the camera
 * toward the framing; a gesture frees it until it resumes, Overview fits the route, arrival settles on the destination.
 */
@Composable
fun GuidanceCameraDriver(
    store: GuidanceStore,
    canvas: MapCanvasState,
    camera: GuidanceCameraState,
    cameraMode: CameraMode,
    bearingMode: BearingMode,
    budget: NavPowerBudget,
    viewport: GuidanceViewport,
    overviewKey: Int,
    arrived: Boolean,
    vehicle: () -> kotlinx.serialization.json.JsonElement?,
) {
    val mode by rememberUpdatedState(navCameraMode(cameraMode, budget))
    val bearing by rememberUpdatedState(bearingMode)
    val area by rememberUpdatedState(viewport)
    val follow = remember { GuidanceFollowCamera() }
    val springs = follow.springs
    val facingService = LocalAppContainer.current.facingService
    val lifecycle = LocalLifecycleOwner.current.lifecycle

    DisposableEffect(canvas, camera) {
        canvas.onUserGesture = { camera.gestureBegan() }
        onDispose { canvas.onUserGesture = null }
    }
    LaunchedEffect(canvas, camera) {
        snapshotFlow { canvas.cameraIdles }.drop(1).collect { if (canvas.lastMoveByUser) camera.gestureEnded(System.currentTimeMillis()) }
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) follow.reset() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(overviewKey) {
        if (overviewKey == 0) return@LaunchedEffect
        val route = store.state.value.route ?: return@LaunchedEffect
        previewOverview(route)?.let { canvas.fitVisible(it, maxZoom = 18.0, durationMs = OVERVIEW_FIT_MS, flat = true, north = true) }
    }
    LaunchedEffect(arrived) {
        if (!arrived) return@LaunchedEffect
        camera.arrive()
        val end = store.state.value.route?.points?.lastOrNull() ?: return@LaunchedEffect
        canvas.flyGuidanceCamera(end, springs.zoom?.value ?: 17.0, springs.pitch?.value ?: 0.0, springs.bearing?.value ?: 0.0, ARRIVAL_FLY_MS)
    }
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val started = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    LaunchedEffect(store, canvas, camera, budget, started) {
        if (!started) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            val nanos = withFrameNanos { it }
            val dt = if (lastNanos == 0L) 0.0 else (nanos - lastNanos) / 1e9
            if (lastNanos != 0L && dt * 1000 < maxOf(budget.minFrameMs, canvas.guidanceFrameMs.toDouble())) continue
            lastNanos = nanos
            val nowMs = System.currentTimeMillis()
            camera.resumeIfDue(nowMs)
            val base = store.state.value.route ?: continue
            val route = if (canvas.usesLaneDivider) base.dividerRoute else base
            val sample = store.samplePuck() ?: continue
            val puck = if (route === base) sample else sample.onDivider(base)
            val shown = if (route === base) puck.shownAt(route) else puck.position
            val facing = facingService.sample()
            canvas.drawGuidancePuck(drawnVehicle(vehicleChoice(vehicle(), travelModeAt(route, puck.s)), budget.allow3d, puck.estimated), puck, shown, facing?.bearing, canvas.deckLiftAt(puck.s))
            val pull = follow.hold(facing)
            if (camera.state != CameraState.Following) continue
            val height = ((area.bottom - area.top) / area.density).toDouble().coerceAtLeast(1.0)
            val frame = follow.frame(route, puck, shown, mode, bearing, height, pull, nowMs, dt)
            canvas.placeGuidanceCamera(frame.at, frame.zoom, frame.pitch, frame.bearing, area.top + frame.focal * (area.bottom - area.top))
        }
    }
}
