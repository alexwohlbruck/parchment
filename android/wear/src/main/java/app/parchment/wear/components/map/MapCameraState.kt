package app.parchment.wear.components.map

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.lib.map.Viewport
import app.parchment.lib.map.WorldCamera
import app.parchment.lib.map.WorldPoint
import app.parchment.lib.map.ZoomRange
import app.parchment.lib.map.coordinatesOf
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import app.parchment.wear.lib.guidance.GuideCamera

/**
 * The map's camera (31i *Wear OS*). The engine owns it while the map is on screen; [camera] is where it last came to
 * rest, in 256-point tile zooms like the rest of `lib/map`, so a moving map never recomposes.
 */
@Stable
class MapCameraState(initial: WorldCamera, following: Boolean) {
    var camera by mutableStateOf(initial)
        private set
    var following by mutableStateOf(following)
    var viewport by mutableStateOf<Viewport?>(null)
        internal set
    /** The style's credits, once it has loaded. */
    var credits by mutableStateOf(emptyList<String>())
        internal set

    internal var nativeMove: ((WorldCamera, Int) -> Unit)? = null
    internal var nativeZoom: ((Double, Int) -> Unit)? = null
    internal fun settled(at: WorldCamera) { camera = at }

    internal var map: MapLibreMap? = null
        set(value) {
            field = value
            if (placed) value?.moveCamera(CameraUpdateFactory.newCameraPosition(camera.toPosition()))
        }

    val placed: Boolean get() = camera.zoom != UNPLACED_ZOOM

    /** The zoom this frame, between rests. */
    val zoom: Double get() = map?.cameraPosition?.zoom?.let { it + ENGINE_ZOOM_OFFSET } ?: camera.zoom

    /** Moves to [to], gliding over [durationMs]; zero jumps there. */
    fun moveTo(to: WorldCamera, durationMs: Int = 0) {
        val target = to.clamped(ZoomRange.DEFAULT)
        nativeMove?.let { return it(target, durationMs) }
        val map = map ?: return run { camera = target }
        val update = CameraUpdateFactory.newCameraPosition(target.toPosition())
        if (durationMs == 0) map.moveCamera(update) else map.easeCamera(update, durationMs)
    }

    /**
     * Guidance's view: the dot [GuideCamera.focal] of the way down a map [heightPx] tall, turned to its bearing. Linear,
     * so one glide runs into the next.
     */
    fun guideTo(to: GuideCamera, heightPx: Double, durationMs: Int) {
        val map = map ?: return
        val position = CameraPosition.Builder()
            .target(LatLng(to.lat, to.lng))
            .zoom(to.zoom)
            .bearing(to.bearing)
            .tilt(0.0)
            .padding(0.0, (2 * to.focal - 1).coerceAtLeast(0.0) * heightPx, 0.0, 0.0)
            .build()
        val update = CameraUpdateFactory.newCameraPosition(position)
        if (durationMs == 0) map.moveCamera(update) else map.easeCamera(update, durationMs, false)
    }

    /** Zooms to [zoom] about the centre. */
    fun zoomTo(zoom: Double, durationMs: Int = 0) {
        nativeZoom?.let { return it(zoom.coerceIn(ZoomRange.DEFAULT.min, ZoomRange.DEFAULT.max), durationMs) }
        val map = map ?: return
        val update = CameraUpdateFactory.zoomTo(zoom.coerceIn(ZoomRange.DEFAULT.min, ZoomRange.DEFAULT.max) - ENGINE_ZOOM_OFFSET)
        if (durationMs == 0) map.moveCamera(update) else map.easeCamera(update, durationMs)
    }

    internal fun settled() {
        map?.cameraPosition?.toWorld()?.let { camera = it }
    }

    companion object {
        const val ZOOM_MS = 250
    }
}

/** The engine draws 512-point tiles, so its zoom is one less than `lib/map`'s for the same scale. */
const val ENGINE_ZOOM_OFFSET = 1.0

/** A camera that hasn't been placed yet: the first layout frames the content. */
const val UNPLACED_ZOOM = -1.0

fun WorldCamera.toPosition(): CameraPosition {
    val at = coordinatesOf(WorldPoint(x, y))
    return CameraPosition.Builder().target(LatLng(at.lat, at.lng)).zoom(zoom - ENGINE_ZOOM_OFFSET).bearing(0.0).tilt(0.0).padding(0.0, 0.0, 0.0, 0.0).build()
}

fun CameraPosition.toWorld(): WorldCamera? = target?.let { WorldCamera.centredOn(it.latitude, it.longitude, zoom + ENGINE_ZOOM_OFFSET) }
