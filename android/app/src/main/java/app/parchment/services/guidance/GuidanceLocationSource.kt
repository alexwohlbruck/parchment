package app.parchment.services.guidance

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import app.parchment.lib.guidance.Fix
import app.parchment.types.Coordinates

// The web's services/guidance/position-source.ts: every fix at high accuracy, at the cadence's interval, no cached fixes.

/** A fix as the engine reads it, times in epoch seconds. */
fun Location.toFix(): Fix = Fix(
    t = time / 1000.0,
    position = Coordinates(latitude, longitude),
    accuracy = if (hasAccuracy()) accuracy.toDouble() else 50.0,
    speed = speed.toDouble().takeIf {
        hasSpeed() && it in 0.0..70.0 && (!hasSpeedAccuracy() || speedAccuracyMetersPerSecond in 0f..3f)
    },
    heading = if (hasBearing() && hasSpeed() && speed > 0.5f) bearing.toDouble() else null,
)

class GuidanceLocationSource(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private var listener: LocationListener? = null
    private var intervalMs = 0L

    var onFix: ((Fix) -> Unit)? = null

    /** Called with false when the system turns location off, and true when it comes back. */
    var onAvailability: ((Boolean) -> Unit)? = null

    val isLocationEnabled: Boolean get() = manager?.isLocationEnabled == true

    private val provider: String
        get() = if (manager?.hasProvider(LocationManager.FUSED_PROVIDER) == true) LocationManager.FUSED_PROVIDER else LocationManager.GPS_PROVIDER

    /** Starts or retunes updates; a no-op when already running at [interval]. Throws without location permission. */
    @SuppressLint("MissingPermission")
    fun start(interval: Long) {
        val manager = manager ?: return
        if (listener != null && interval == intervalMs) return
        stop()
        intervalMs = interval
        val request = LocationRequest.Builder(interval)
            .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
            .setMinUpdateIntervalMillis(interval)
            .setMinUpdateDistanceMeters(0f)
            .setMaxUpdateDelayMillis(0)
            .build()
        val fresh = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                onFix?.invoke(location.toFix())
            }

            override fun onProviderDisabled(provider: String) {
                onAvailability?.invoke(false)
            }

            override fun onProviderEnabled(provider: String) {
                onAvailability?.invoke(true)
            }
        }
        listener = fresh
        manager.requestLocationUpdates(provider, request, context.mainExecutor, fresh)
    }

    fun stop() {
        listener?.let { manager?.removeUpdates(it) }
        listener = null
        intervalMs = 0
    }
}
