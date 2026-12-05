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
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import kotlin.math.abs

private const val PLACEHOLDER_STYLE_URL = "https://demotiles.maplibre.org/style.json"
private const val LOCATE_ZOOM = 15.0

/** The one handle the rest of the app has on the map engine. */
@Stable
class MapCanvasState {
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
fun rememberMapCanvasState() = remember { MapCanvasState() }

@Composable
fun MapCanvas(state: MapCanvasState, modifier: Modifier = Modifier) {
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
            map.setStyle(PLACEHOLDER_STYLE_URL)
            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
            }
            map.addOnCameraMoveListener { state.bearing = map.cameraPosition.bearing.toFloat() }
            state.map = map
        }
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
