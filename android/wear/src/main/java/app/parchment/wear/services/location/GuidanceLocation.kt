package app.parchment.wear.services.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.os.Looper
import app.parchment.lib.guidance.Fix
import app.parchment.types.Coordinates
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority

/** Fused fixes while the watch guides (31k): high accuracy at the session's cadence, until [stop]. */
class GuidanceLocation(context: Context) {
    private val client = LocationServices.getFusedLocationProviderClient(context)
    private var callback: LocationCallback? = null

    @SuppressLint("MissingPermission")
    fun start(intervalMs: Long, settle: Boolean, onFix: (Fix) -> Unit) {
        stop()
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, intervalMs)
            .setMinUpdateIntervalMillis(intervalMs)
            .setWaitForAccurateLocation(settle)
            .build()
        val next = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                result.locations.forEach { onFix(it.toFix()) }
            }
        }
        callback = next
        client.requestLocationUpdates(request, next, Looper.getMainLooper())
    }

    fun stop() {
        callback?.let(client::removeLocationUpdates)
        callback = null
    }
}

private fun Location.toFix() = Fix(
    t = time / 1000.0,
    position = Coordinates(latitude, longitude),
    accuracy = if (hasAccuracy()) accuracy.toDouble() else 50.0,
    speed = if (hasSpeed()) speed.toDouble() else null,
    heading = if (hasBearing()) bearing.toDouble() else null,
)
