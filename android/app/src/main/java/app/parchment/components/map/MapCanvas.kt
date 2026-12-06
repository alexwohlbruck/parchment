package app.parchment.components.map

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.parchment.lib.map.MapCamera
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import kotlin.math.abs

private const val LOCATE_ZOOM = 15.0

/** A style for the canvas, and whether each of its grouped layers shows once it loads. */
class MapCanvasStyle(val json: String, val layerVisibility: Map<String, Boolean>)

/** The one handle the rest of the app has on the map engine. */
@Stable
class MapCanvasState(internal val initialCamera: MapCamera) {
    internal var map: MapLibreMap? by mutableStateOf(null)

    var bearing by mutableFloatStateOf(0f)
        internal set

    val isRotated: Boolean get() = abs(bearing) > 0.5f

    var isFollowingUser by mutableStateOf(false)
        internal set

    /** Pixels of map hidden under UI at the bottom edge; keeps the attribution in view. */
    var bottomInset by mutableIntStateOf(0)

    /** Pixels a sheet covers at the bottom, which the camera centres above. */
    var bottomPadding by mutableIntStateOf(0)

    fun resetNorth() {
        map?.animateCamera(CameraUpdateFactory.bearingTo(0.0))
    }

    /** Requires location permission to have been granted. */
    @SuppressLint("MissingPermission")
    fun followUserLocation(context: Context) {
        val map = map ?: return
        val style = map.style ?: return
        map.locationComponent.apply {
            if (!isLocationComponentActivated) {
                activateLocationComponent(LocationComponentActivationOptions.builder(context, style).build())
                addOnCameraTrackingChangedListener(trackingListener)
            }
            isLocationComponentEnabled = true
            cameraMode = CameraMode.TRACKING
            zoomWhileTracking(LOCATE_ZOOM)
        }
        isFollowingUser = true
    }

    private val trackingListener = object : OnCameraTrackingChangedListener {
        override fun onCameraTrackingDismissed() {
            isFollowingUser = false
        }

        override fun onCameraTrackingChanged(currentMode: Int) {
            isFollowingUser = currentMode != CameraMode.NONE
        }
    }
}

@Composable
fun rememberMapCanvasState(initialCamera: MapCamera) = remember { MapCanvasState(initialCamera) }

@Composable
fun MapCanvas(state: MapCanvasState, style: MapCanvasStyle?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember { MapView(context).apply { onCreate(null) } }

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
            state.map = null
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            map.cameraPosition = state.initialCamera.toCameraPosition()
            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
            }
            map.addOnCameraMoveListener { state.bearing = map.cameraPosition.bearing.toFloat() }
            state.map = map
        }
    }

    LaunchedEffect(state.map, style) {
        val map = state.map ?: return@LaunchedEffect
        if (style == null) return@LaunchedEffect
        map.setStyle(Style.Builder().fromJson(style.json)) { loaded -> loaded.applyLayerVisibility(style.layerVisibility) }
    }

    LaunchedEffect(state.map, state.bottomInset) {
        val map = state.map ?: return@LaunchedEffect
        val margin = map.uiSettings.attributionMarginLeft
        map.uiSettings.setAttributionMargins(margin, 0, 0, state.bottomInset + margin)
    }

    LaunchedEffect(state.map, state.bottomPadding) {
        state.map?.moveCamera(CameraUpdateFactory.paddingTo(0.0, 0.0, 0.0, state.bottomPadding.toDouble()))
    }

    AndroidView(factory = { mapView }, modifier = modifier)
}

private fun MapCamera.toCameraPosition() = CameraPosition.Builder()
    .target(LatLng(lat, lng))
    .zoom(zoom)
    .bearing(bearing)
    .tilt(pitch)
    .build()

/** A layer stays hidden while any of its groups is off. */
private fun Style.applyLayerVisibility(visibility: Map<String, Boolean>) {
    for ((id, visible) in visibility) {
        getLayer(id)?.setProperties(PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE))
    }
}
