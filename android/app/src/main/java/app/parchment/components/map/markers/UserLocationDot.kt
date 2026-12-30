package app.parchment.components.map.markers

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.ColorUtils
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.map.beamMoved
import app.parchment.lib.map.beamSpread
import app.parchment.services.device.CompassService
import kotlinx.coroutines.delay
import org.maplibre.android.location.CompassEngine
import org.maplibre.android.location.CompassListener
import org.maplibre.android.location.LocationComponentOptions
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.Style

// The web's UserLocationMarker.vue in dot mode, through the location component: the primary dot, its accuracy ring
// pulsing three times, and the compass beam fanned by the compass's accuracy, hidden until there's a heading.

private const val DOT = "self-dot"
private const val BEAM = "self-beam"
private const val NONE = "self-none"
private const val PULSE_MS = 2500L
private const val PULSES = 3
/** The web's ring: 40 dp across, growing to 1.6× as it fades. */
private const val PULSE_RADIUS_DP = 32f
private const val PULSE_ALPHA = 0.12f
/** Spreads are drawn to this step, so a wobbling accuracy doesn't redraw the beam. */
private const val SPREAD_STEP = 0.05

/** Dresses the location dot outside guidance, and runs the compass only while it shows. */
@Composable
fun UserLocationDotEffect(state: MapCanvasState) {
    val context = LocalContext.current
    val compass = LocalAppContainer.current.compassService
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val shown = state.locationShown && state.guidance == null && state.loadedStyle != null
    val engine = remember(compass) { ServiceCompassEngine(compass) }
    val reading by compass.reading.collectAsStateWithLifecycle()

    DisposableEffect(shown, compass) {
        val release = if (shown) compass.acquire() else null
        onDispose { release?.invoke() }
    }
    val heading = reading.heading
    val spread = Math.round(beamSpread(reading.accuracy) / SPREAD_STEP) * SPREAD_STEP
    val known = heading != null
    LaunchedEffect(shown, state.loadedStyle, primary) {
        if (!shown) return@LaunchedEffect
        val component = state.map?.locationComponent?.takeIf { it.isLocationComponentActivated } ?: return@LaunchedEffect
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        style.addLocationDotImages(primary, context.resources.displayMetrics.density)
        component.compassEngine = engine
        component.renderMode = RenderMode.COMPASS
        component.setMaxAnimationFps(30)
        component.applyStyle(locationDotOptions(context, primary, pulse = true))
        delay(PULSE_MS * PULSES)
        component.applyStyle(locationDotOptions(context, primary, pulse = false))
    }
    LaunchedEffect(shown, state.loadedStyle, primary, known, spread) {
        val style = state.loadedStyle?.style?.takeIf { shown } ?: return@LaunchedEffect
        val density = context.resources.displayMetrics.density
        val beam = if (known) headingBeam(primary, spread, density) else headingBeamEmpty(density)
        style.addImage(BEAM, beam)
    }
    LaunchedEffect(shown, heading) {
        val location = state.map?.locationComponent?.takeIf { shown && it.isLocationComponentActivated }?.lastKnownLocation
        if (location != null) compass.setPosition(location.latitude, location.longitude)
        if (shown && heading != null) engine.push(heading)
    }
}

/** The dot's images; the beam stays empty until a heading draws it. */
fun Style.addLocationDotImages(primary: Int, density: Float) {
    addImage(DOT, locationDot(primary, density))
    addImage(NONE, Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
    if (getImage(BEAM) == null) addImage(BEAM, headingBeamEmpty(density))
}

fun locationDotOptions(context: Context, primary: Int, pulse: Boolean) = LocationComponentOptions.builder(context)
    .foregroundName(DOT).foregroundStaleName(DOT).gpsName(DOT)
    .backgroundName(NONE).backgroundStaleName(NONE)
    .bearingName(BEAM)
    .accuracyAlpha(0f)
    .accuracyAnimationEnabled(false)
    .minZoomIconScale(1f).maxZoomIconScale(1f)
    .pulseEnabled(pulse)
    .pulseColor(ColorUtils.setAlphaComponent(primary, 255))
    .pulseAlpha(PULSE_ALPHA)
    .pulseMaxRadius(PULSE_RADIUS_DP)
    .pulseSingleDuration(PULSE_MS.toFloat())
    .build()

/** The location component's compass, fed from [CompassService] and turned only past the web's degree. */
private class ServiceCompassEngine(private val compass: CompassService) : CompassEngine {
    private val listeners = mutableSetOf<CompassListener>()
    private var last: Pair<Double, Double>? = null

    fun push(heading: Double) {
        val next = heading to 0.0
        if (!beamMoved(last, next)) return
        last = next
        listeners.forEach { it.onCompassChanged(heading.toFloat()) }
    }

    override fun addCompassListener(compassListener: CompassListener) {
        listeners += compassListener
    }

    override fun removeCompassListener(compassListener: CompassListener) {
        listeners -= compassListener
    }

    override fun getLastHeading(): Float = (last?.first ?: compass.reading.value.heading ?: 0.0).toFloat()

    override fun getLastAccuracySensorStatus(): Int = android.hardware.SensorManager.SENSOR_STATUS_ACCURACY_HIGH
}
