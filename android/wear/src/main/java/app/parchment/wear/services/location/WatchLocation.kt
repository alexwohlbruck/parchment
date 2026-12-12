package app.parchment.wear.services.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import androidx.core.content.ContextCompat
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

data class Here(val lat: Double, val lng: Double)

/** Where the map's dot goes: the fix, its accuracy in metres and the compass heading, when known. */
data class MapFix(val lat: Double, val lng: Double, val accuracyM: Float? = null, val headingDeg: Float? = null)

/**
 * One coarse fix for travel times and plans (31 *Budgets*); continuous fixes and heading only while the map is on
 * screen (31i *On the watch*).
 */
class WatchLocation(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val sensors = context.getSystemService(SensorManager::class.java)

    val granted: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    val preciseGranted: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    /** A fix a second at high accuracy, joined with the heading; stops when the collector does. */
    fun fixes(): Flow<MapFix> = combine(positions(), headings().onStart { emit(null) }) { position, heading ->
        position.copy(headingDeg = heading)
    }

    @Suppress("MissingPermission")
    private fun positions(): Flow<MapFix> = callbackFlow {
        if (!granted) {
            close()
            return@callbackFlow
        }
        val listener = LocationListener { trySend(MapFix(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy else null)) }
        manager.getLastKnownLocation(LocationManager.FUSED_PROVIDER)?.let { trySend(MapFix(it.latitude, it.longitude, if (it.hasAccuracy()) it.accuracy else null)) }
        val request = LocationRequest.Builder(FIX_INTERVAL_MS).setQuality(LocationRequest.QUALITY_HIGH_ACCURACY).build()
        manager.requestLocationUpdates(LocationManager.FUSED_PROVIDER, request, context.mainExecutor, listener)
        awaitClose { manager.removeUpdates(listener) }
    }

    /** Compass heading from the rotation vector, in degrees from north, only after it turns [HEADING_STEP_DEG]. */
    private fun headings(): Flow<Float?> = callbackFlow {
        val sensor = sensors?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        if (sensor == null) {
            close()
            return@callbackFlow
        }
        val rotation = FloatArray(9)
        val angles = FloatArray(3)
        var last: Float? = null
        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rotation, event.values)
                SensorManager.getOrientation(rotation, angles)
                val heading = (Math.toDegrees(angles[0].toDouble()).toFloat() + 360f) % 360f
                val previous = last
                if (previous == null || abs(((heading - previous + 540f) % 360f) - 180f) >= HEADING_STEP_DEG) {
                    last = heading
                    trySend(heading)
                }
            }

            override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) = Unit
        }
        sensors.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        awaitClose { sensors.unregisterListener(listener) }
    }

    @Suppress("MissingPermission")
    suspend fun current(): Here? {
        if (!granted) return null
        val fresh = withTimeoutOrNull(FIX_TIMEOUT_MS) {
            suspendCancellableCoroutine { continuation ->
                val signal = android.os.CancellationSignal()
                continuation.invokeOnCancellation { signal.cancel() }
                manager.getCurrentLocation(LocationManager.FUSED_PROVIDER, signal, context.mainExecutor) { continuation.resume(it) }
            }
        }
        val fix = fresh ?: manager.getProviders(true).firstNotNullOfOrNull { manager.getLastKnownLocation(it) }
        return fix?.let { Here(it.latitude, it.longitude) }
    }

    private companion object {
        const val FIX_TIMEOUT_MS = 10_000L
        const val FIX_INTERVAL_MS = 1_000L
        const val HEADING_STEP_DEG = 5f
    }
}
