package app.parchment.components.guidance

import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.guidance.BearingMode
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.CameraState
import app.parchment.lib.guidance.FacingPull
import app.parchment.lib.guidance.FramingInput
import app.parchment.lib.guidance.holdBearing
import app.parchment.lib.guidance.FramingSpeed
import app.parchment.lib.guidance.GuidanceCameraState
import app.parchment.lib.guidance.NavPowerBudget
import app.parchment.lib.guidance.PowerSaver
import app.parchment.lib.guidance.Spring
import app.parchment.lib.guidance.drawnPoint
import app.parchment.lib.guidance.drawnVehicle
import app.parchment.lib.guidance.vehicleChoice
import app.parchment.lib.guidance.frameCamera
import app.parchment.lib.guidance.framingSpeed
import app.parchment.lib.guidance.holdZoom
import app.parchment.lib.guidance.navCameraMode
import app.parchment.lib.guidance.navPowerBudget
import app.parchment.lib.guidance.previewOverview
import app.parchment.lib.guidance.stepAngleSpring
import app.parchment.lib.guidance.stepSpring
import app.parchment.lib.guidance.travelModeAt
import app.parchment.stores.guidance.GuidanceStore
import kotlinx.coroutines.flow.drop

private const val ZOOM_SMOOTH_SEC = 1.2
private const val PITCH_SMOOTH_SEC = 1.0
private const val BEARING_SMOOTH_SEC = 0.5
private const val OVERVIEW_FIT_MS = 900
private const val ARRIVAL_FLY_MS = 1500

/** What Low Power Mode / Battery Saver lets navigation spend on drawing. */
@Composable
fun rememberPowerBudget(): NavPowerBudget {
    val power = LocalContext.current.getSystemService(PowerManager::class.java)
    return remember(power?.isPowerSaveMode) { navPowerBudget(if (power?.isPowerSaveMode == true) PowerSaver.Normal else PowerSaver.Off) }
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
    val springs = remember { CameraSprings() }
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
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_START) springs.reset() }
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
    LaunchedEffect(store, canvas, camera) {
        val speed = FramingSpeed()
        var heldZoom: Double? = null
        var heldFacing: Double? = null
        var lastNanos = 0L
        while (true) {
            val nanos = withFrameNanos { it }
            val dt = if (lastNanos == 0L) 0.0 else (nanos - lastNanos) / 1e9
            if (lastNanos != 0L && dt * 1000 < budget.minFrameMs) continue
            lastNanos = nanos
            val nowMs = System.currentTimeMillis()
            camera.resumeIfDue(nowMs)
            val route = store.state.value.route ?: continue
            val puck = store.samplePuck() ?: continue
            val shown = if (puck.snapped) drawnPoint(route, puck.s) else puck.position
            val travelMode = travelModeAt(route, puck.s)
            val facing = facingService.sample()
            drawGuidancePuck(canvas, drawnVehicle(vehicleChoice(vehicle(), travelMode), budget.allow3d), puck, shown, facing?.bearing, canvas.deckLiftAt(puck.s))
            heldFacing = facing?.compass?.let { holdBearing(heldFacing, it) }
            if (camera.state != CameraState.Following) continue
            val height = ((area.bottom - area.top) / area.density).toDouble().coerceAtLeast(1.0)
            val target = frameCamera(
                FramingInput(
                    route, puck, mode, bearing, travelMode, height,
                    speed = speed.step(framingSpeed(route, puck, travelMode), nowMs / 1000.0),
                    facing = heldFacing?.takeIf { facing != null && facing.weight > 0 }?.let { FacingPull(it, facing!!.weight) },
                ),
            )
            heldZoom = holdZoom(heldZoom, target.zoom, target.framingManeuver)
            val zoom = springs.zoom(heldZoom!!, dt)
            val pitch = springs.pitch(target.pitch, dt)
            val heading = springs.bearing(target.bearing, dt)
            canvas.placeGuidanceCamera(shown, zoom, pitch, heading, area.top + target.focal * (area.bottom - area.top))
        }
    }
}

/** The zoom, pitch and bearing springs; a reset jumps them to their next target, as on returning to the app. */
private class CameraSprings {
    var zoom: Spring? = null
    var pitch: Spring? = null
    var bearing: Spring? = null

    fun reset() {
        zoom = null
        pitch = null
        bearing = null
    }

    fun zoom(target: Double, dt: Double) = step(zoom ?: Spring(target).also { zoom = it }, target, ZOOM_SMOOTH_SEC, dt)

    fun pitch(target: Double, dt: Double) = step(pitch ?: Spring(target).also { pitch = it }, target, PITCH_SMOOTH_SEC, dt)

    fun bearing(target: Double, dt: Double): Double {
        val spring = bearing ?: Spring(target).also { bearing = it }
        return if (dt <= 0) spring.value else stepAngleSpring(spring, target, BEARING_SMOOTH_SEC, dt)
    }

    private fun step(spring: Spring, target: Double, smooth: Double, dt: Double) = if (dt <= 0) spring.value else stepSpring(spring, target, smooth, dt)
}
