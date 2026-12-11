package app.parchment.services.device

import android.content.Context
import android.hardware.GeomagneticField
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import app.parchment.lib.guidance.CompassReading
import kotlin.math.abs
import kotlin.math.asin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

// The web's orientation.service.ts: the phone's compass heading to true north, how sure it is, and its tilt.

/** A heading change worth telling anyone about, degrees; the beam and puck ignore less. */
private const val HEADING_STEP_DEG = 1.0
private const val TILT_STEP_DEG = 2.0
/** Declination barely changes across a city; recomputed past this many degrees of travel. */
private const val DECLINATION_STEP_DEG = 0.5

/**
 * The rotation vector sensor while anyone [acquire]s it, paused in the background unless [guiding]. Readings arrive
 * only when the heading turns a degree, the tilt two, or the accuracy changes.
 */
class CompassService(context: Context) : SensorEventListener {
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val window = context.getSystemService(WindowManager::class.java)
    private val sensor = sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val _reading = MutableStateFlow(CompassReading(null, null, null))
    val reading: StateFlow<CompassReading> = _reading.asStateFlow()

    private var holders = 0
    private var listening = false
    private var foreground = true
    private var status = SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM
    private var declination = 0.0
    private var declinationAt: Pair<Double, Double>? = null
    private val matrix = FloatArray(9)
    private val remapped = FloatArray(9)
    private val angles = FloatArray(3)

    var guiding = false
        set(value) {
            field = value
            sync()
        }

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { foreground = true; sync() }
            override fun onStop(owner: LifecycleOwner) { foreground = false; sync() }
        })
    }

    /** Starts the compass for a caller; the returned function releases it. */
    fun acquire(): () -> Unit {
        holders++
        sync()
        var released = false
        return {
            if (!released) {
                released = true
                holders--
                sync()
            }
        }
    }

    /** Where the traveller is, for magnetic declination. */
    fun setPosition(lat: Double, lng: Double) {
        val last = declinationAt
        if (last != null && abs(last.first - lat) < DECLINATION_STEP_DEG && abs(last.second - lng) < DECLINATION_STEP_DEG) return
        declinationAt = lat to lng
        declination = GeomagneticField(lat.toFloat(), lng.toFloat(), 0f, System.currentTimeMillis()).declination.toDouble()
    }

    private fun sync() {
        val want = sensor != null && holders > 0 && (foreground || guiding)
        if (want == listening) return
        listening = want
        if (want) sensors?.registerListener(this, sensor, SensorManager.SENSOR_DELAY_UI)
        else {
            sensors?.unregisterListener(this)
            _reading.value = CompassReading(null, null, null)
        }
    }

    override fun onSensorChanged(event: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(matrix, event.values)
        val tilt = Math.toDegrees(asin(matrix[7].toDouble().coerceIn(-1.0, 1.0)))
        val (x, y) = when (window?.defaultDisplay?.rotation) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(matrix, x, y, remapped)
        SensorManager.getOrientation(remapped, angles)
        val heading = (Math.toDegrees(angles[0].toDouble()) + declination + 360) % 360
        val estimate = event.values.getOrNull(4)?.takeIf { it >= 0 }?.let { Math.round(Math.toDegrees(it.toDouble()) / 5) * 5.0 }
        val next = CompassReading(heading, estimate ?: accuracyOf(status), tilt)
        val last = _reading.value
        val turned = last.heading?.let { abs(((heading - it + 540) % 360) - 180) >= HEADING_STEP_DEG } ?: true
        val tilted = last.tilt?.let { abs(tilt - it) >= TILT_STEP_DEG } ?: true
        if (turned || tilted || last.accuracy != next.accuracy) _reading.value = next
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        status = accuracy
    }

    /** The sensor's calibration as the web's degrees of doubt: negative is uncalibrated. */
    private fun accuracyOf(status: Int): Double = when (status) {
        SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> 10.0
        SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> 25.0
        SensorManager.SENSOR_STATUS_ACCURACY_LOW -> 45.0
        else -> -1.0
    }
}
