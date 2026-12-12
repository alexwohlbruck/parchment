package app.parchment.wear.stores.outdoors

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import app.parchment.lib.outdoors.WatchMapStyle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The map's look (31n), and the height the barometer reads for the Outdoors map. */
class OutdoorsStore(private val prefs: SharedPreferences, private val sensors: SensorManager?, private val lastLocation: suspend () -> Location?) {
    private val _chosen = MutableStateFlow(prefs.getString(STYLE, null)?.let { runCatching { WatchMapStyle.valueOf(it) }.getOrNull() } ?: WatchMapStyle.standard)
    val chosen: StateFlow<WatchMapStyle> = _chosen.asStateFlow()
    private var tripStyle: WatchMapStyle? = null
    private val _style = MutableStateFlow(_chosen.value)
    /** What maps draw: a trip's Outdoors, else the choice. */
    val style: StateFlow<WatchMapStyle> = _style.asStateFlow()

    private val _elevation = MutableStateFlow<Double?>(null)
    /** Metres above sea level, while a map wants it. */
    val elevation: StateFlow<Double?> = _elevation.asStateFlow()

    /** A fixed height for emulators, which have no barometer (`--es altitude`). */
    var fixedElevation: Double? = null
        set(value) {
            field = value
            _elevation.value = value
        }

    private var readers = 0
    private var offset: Double? = null
    private val listener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val pressure = barometricAltitude(event.values[0].toDouble())
            offset?.let { _elevation.value = pressure + it }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
    }

    fun choose(style: WatchMapStyle) {
        _chosen.value = style
        tripStyle = null
        prefs.edit().putString(STYLE, style.name).apply()
        _style.value = style
    }

    fun setTripStyle(style: WatchMapStyle?) {
        tripStyle = style
        _style.value = style ?: _chosen.value
    }

    /** The barometer, corrected at the first fix by its height above sea level. */
    @SuppressLint("MissingPermission")
    suspend fun startElevation() {
        readers++
        if (readers > 1 || fixedElevation != null) return
        val sensor = sensors?.getDefaultSensor(Sensor.TYPE_PRESSURE) ?: return
        val fix = runCatching { lastLocation() }.getOrNull()
        val reference = fix?.let { if (it.hasMslAltitude()) it.mslAltitudeMeters else if (it.hasAltitude()) it.altitude else null }
        sensors.registerListener(object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                sensors.unregisterListener(this)
                offset = reference?.let { it - barometricAltitude(event.values[0].toDouble()) } ?: 0.0
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
        }, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    fun stopElevation() {
        readers = (readers - 1).coerceAtLeast(0)
        if (readers == 0 && fixedElevation == null) {
            sensors?.unregisterListener(listener)
            _elevation.value = null
        }
    }

    private fun barometricAltitude(hPa: Double) = SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, hPa.toFloat()).toDouble()

    private companion object {
        const val STYLE = "map-style"
    }
}
