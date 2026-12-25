package app.parchment.components.map.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.mapAttributions
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.camera.LOCATE_ZOOM
import app.parchment.lib.map.camera.LocateMove
import app.parchment.lib.map.camera.Padding
import app.parchment.lib.map.camera.flyToDurationMs
import app.parchment.lib.map.camera.locateMove
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.types.MapBounds
import kotlin.math.roundToInt
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdate
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.maps.MapLibreMap

private const val STEP_MS = 300

/** MapLibre behind [MapEngine]: the default, and always there. */
internal class MapLibreEngine(private val map: MapLibreMap, private val state: MapCanvasState) : MapEngine {
    override val isReady: Boolean get() = state.loadedStyle != null

    override val camera: MapCamera?
        get() = map.cameraPosition.let { c -> c.target?.let { MapCamera(it.latitude, it.longitude, c.zoom, c.bearing, c.tilt) } }

    override val maxPitch: Double get() = map.maxPitch

    override fun resetNorth() =
        map.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(map.cameraPosition).bearing(0.0).tilt(0.0).build()))

    override fun orient(bearing: Double) = map.animateCamera(CameraUpdateFactory.bearingTo(bearing), STEP_MS)

    override fun snapRotation(bearing: Double) = map.easeCamera(CameraUpdateFactory.bearingTo(bearing), STEP_MS)

    override fun tilt(to: Double) = map.animateCamera(CameraUpdateFactory.tiltTo(to), STEP_MS)

    override fun zoom(by: Double) = map.animateCamera(CameraUpdateFactory.zoomBy(by), STEP_MS)

    override fun pan(from: PointF, to: PointF) {
        val target = map.projection.fromScreenLocation(to)
        val shift = map.projection.fromScreenLocation(from)
        val camera = map.cameraPosition.target ?: return
        map.animateCamera(CameraUpdateFactory.newLatLng(LatLng(camera.latitude + target.latitude - shift.latitude, camera.longitude + target.longitude - shift.longitude)), STEP_MS)
    }

    override fun jump(camera: MapCamera) = map.moveCamera(camera.toUpdate())

    override fun jump(center: Coordinates, zoom: Double) = map.moveCamera(CameraUpdateFactory.newLatLngZoom(center.toLatLng(), zoom))

    override fun fly(center: Coordinates, zoom: Double) =
        map.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(map.cameraPosition).target(center.toLatLng()).zoom(zoom).build()))

    override fun fly(camera: MapCamera) = map.animateCamera(camera.toUpdate())

    /** Moves at the state's locate speed (`locateMove`). */
    @SuppressLint("MissingPermission")
    override fun locate(context: Context) {
        val style = map.style ?: return
        map.locationComponent.apply {
            if (!isLocationComponentActivated) {
                activateLocationComponent(LocationComponentActivationOptions.builder(context, style).build())
                addOnCameraTrackingChangedListener(trackingListener)
            }
            isLocationComponentEnabled = true
            state.locationShown = true
            val location = lastKnownLocation
            if (location == null) {
                cameraMode = CameraMode.TRACKING
                zoomWhileTracking(LOCATE_ZOOM)
            } else {
                setCameraMode(CameraMode.TRACKING, locateDurationMs(location.latitude, location.longitude), LOCATE_ZOOM, null, null, null)
            }
        }
        state.isFollowingUser = true
    }

    private fun locateDurationMs(lat: Double, lng: Double): Long = when (val move = locateMove(state.locateSpeed, lat, lng)) {
        is LocateMove.Jump -> 0
        is LocateMove.Fly -> move.durationMs ?: run {
            val camera = map.cameraPosition
            val from = camera.target ?: return@run 0L
            val (width, height) = state.size ?: return@run 0L
            flyToDurationMs(from.latitude, from.longitude, camera.zoom, lat, lng, LOCATE_ZOOM, width, height).toLong()
        }
    }

    private val trackingListener = object : OnCameraTrackingChangedListener {
        override fun onCameraTrackingDismissed() {
            state.isFollowingUser = false
        }

        override fun onCameraTrackingChanged(currentMode: Int) {
            state.isFollowingUser = currentMode != CameraMode.NONE
        }
    }

    override fun setPadding(covered: Padding) =
        map.moveCamera(CameraUpdateFactory.paddingTo(covered.left, covered.top, covered.right, covered.bottom))

    override fun fit(bounds: GeometryBounds, edges: Padding, covered: Padding, maxZoom: Double, durationMs: Int, flat: Boolean, north: Boolean) {
        val camera = CameraPosition.Builder(map.cameraPosition)
            .apply { if (flat) tilt(0.0) }
            .apply { if (north) bearing(0.0) }
            .padding(covered.left, covered.top, covered.right, covered.bottom)
            .build()
        val latLngBounds = LatLngBounds.from(bounds.maxLat, bounds.maxLng, bounds.minLat, bounds.minLng)
        val inside = intArrayOf(edges.left.roundToInt(), edges.top.roundToInt(), edges.right.roundToInt(), edges.bottom.roundToInt())
        // A steep pitch can leave no camera that fits; fit flat and keep the pitch.
        val fitted = map.getCameraForLatLngBounds(latLngBounds, inside, camera.bearing, camera.tilt)
            ?: map.getCameraForLatLngBounds(latLngBounds, inside, camera.bearing, 0.0) ?: return
        // The fit's own padding is symmetric about the area above the sheet, so its target stays put under the map's padding.
        map.easeCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(camera).target(fitted.target).zoom(minOf(fitted.zoom, maxZoom)).build(),
            ),
            durationMs,
        )
    }

    override fun setGuidanceCamera(camera: MapCamera, covered: Padding, move: CameraMove, durationMs: Int) {
        val update = camera.toUpdate(covered)
        when (move) {
            CameraMove.Jump -> map.moveCamera(update)
            CameraMove.Ease -> map.easeCamera(update, durationMs)
            CameraMove.Fly -> map.animateCamera(update, durationMs)
        }
    }

    override fun setGestures(scroll: Boolean, doubleTap: Boolean) = map.uiSettings.run {
        isScrollGesturesEnabled = scroll
        isDoubleTapGesturesEnabled = doubleTap
        isQuickZoomGesturesEnabled = doubleTap
    }

    override fun screenPoint(of: Coordinates, behindGlobe: Boolean): PointF? {
        val latLng = of.toLatLng()
        if (!behindGlobe && map.projection.isLocationOccluded(latLng)) return null
        return map.projection.toScreenLocation(latLng)
    }

    override fun coordinates(at: PointF): Coordinates? = map.projection.fromScreenLocation(at).let { Coordinates(it.latitude, it.longitude) }

    override fun metersPerPixel(lat: Double): Double? = map.projection.getMetersPerPixelAtLatitude(lat)

    override fun attributions() = mapAttributions(map)

    override fun visibleBounds(): MapBounds? =
        map.projection.visibleRegion.latLngBounds.let { MapBounds(it.latitudeNorth, it.latitudeSouth, it.longitudeEast, it.longitudeWest) }
}

private fun Coordinates.toLatLng() = LatLng(lat, lng)

private fun MapCamera.toUpdate(covered: Padding? = null): CameraUpdate = CameraUpdateFactory.newCameraPosition(
    CameraPosition.Builder().target(LatLng(lat, lng)).zoom(zoom).bearing(bearing).tilt(pitch)
        .apply { covered?.let { padding(it.left, it.top, it.right, it.bottom) } }
        .build(),
)
