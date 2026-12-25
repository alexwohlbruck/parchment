package app.parchment.services.devices

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import app.parchment.lib.devices.RequestFix
import app.parchment.lib.friends.FriendLocation
import app.parchment.lib.friends.LocationData
import com.google.android.gms.location.CurrentLocationRequest
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.Task
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import app.parchment.ParchmentApp

/** Fixes for reports and requests. A report never starts a location session of its own; a request takes one fix. */
object DeviceLocator {
    /** The fix the provider already holds, when it's recent enough to send. */
    @SuppressLint("MissingPermission")
    suspend fun last(context: Context, maxAgeMs: Long = FriendLocation.MAX_RESEND_FIX_AGE_MS): Location? = runCatching {
        LocationServices.getFusedLocationProviderClient(context).lastLocation.await()
    }.getOrNull()?.takeIf { System.currentTimeMillis() - it.time < maxAgeMs && it.hasAccuracy() }

    /** One fix at the chosen accuracy; the provider answers from a fix under a minute old by itself. */
    @SuppressLint("MissingPermission")
    suspend fun current(context: Context, accuracy: RequestFix.Accuracy, timeoutMs: Long): Location? {
        val request = CurrentLocationRequest.Builder()
            .setPriority(if (accuracy == RequestFix.Accuracy.High) Priority.PRIORITY_HIGH_ACCURACY else Priority.PRIORITY_BALANCED_POWER_ACCURACY)
            .setDurationMillis(timeoutMs)
            .setMaxUpdateAgeMillis(RequestFix.FRESH_MS)
            .setGranularity(Granularity.GRANULARITY_PERMISSION_LEVEL)
            .build()
        val cancel = CancellationTokenSource()
        return runCatching { LocationServices.getFusedLocationProviderClient(context).getCurrentLocation(request, cancel.token).await() }
            .getOrNull()
    }

    /** Battery saver means no high-accuracy fixes for requests and a smaller budget. */
    fun saving(context: Context) = (context.applicationContext as ParchmentApp).container.powerStore.saving.value

    /**
     * Steps 2–4 of *The device's answer*: the cache when it will do, else one fix under the budget. [still] and [moving]
     * come from the sharing service's motion when it runs.
     */
    suspend fun fix(context: Context, still: Boolean, moving: Boolean, ledger: RequestLedger, now: Long = System.currentTimeMillis()): Location? {
        val cached = last(context, Long.MAX_VALUE)
        val decision = RequestFix.decide(
            RequestFix.Context(
                now, cached?.let { RequestFix.Cached(it.time, it.accuracy.toDouble(), it.takeIf { l -> l.hasSpeed() }?.speed?.toDouble()) },
                still, moving, saving(context), ledger.budget(),
            ),
        )
        return when (decision) {
            RequestFix.Decision.Cached -> cached
            RequestFix.Decision.Nothing -> null
            is RequestFix.Decision.Locate -> {
                ledger.record(decision.accuracy, now)
                current(context, decision.accuracy, decision.timeoutMs)
                    ?: cached?.takeIf { RequestFix.fallback(null, it.time, System.currentTimeMillis()) != null }
            }
        }
    }

    fun data(location: Location) = LocationData(
        lat = location.latitude,
        lng = location.longitude,
        accuracy = location.takeIf { it.hasAccuracy() }?.accuracy?.toDouble(),
        altitude = location.takeIf { it.hasAltitude() }?.altitude,
        altitudeAccuracy = location.takeIf { it.hasVerticalAccuracy() }?.verticalAccuracyMeters?.toDouble(),
        heading = location.takeIf { it.hasBearing() }?.bearing?.toDouble(),
        speed = location.takeIf { it.hasSpeed() }?.speed?.toDouble(),
        timestamp = location.time.toDouble(),
    )

    private suspend fun <T> Task<T>.await(): T? = suspendCancellableCoroutine { continuation ->
        addOnSuccessListener { continuation.resume(it) }
        addOnFailureListener { continuation.resume(null) }
        addOnCanceledListener { continuation.resume(null) }
    }
}

/** The last 20 answered request ids, so a push and the socket answer once, and the hourly fix budget. */
class RequestLedger(context: Context) {
    private val prefs = context.getSharedPreferences("location-requests", Context.MODE_PRIVATE)

    @Synchronized
    fun claim(requestId: String): Boolean {
        val answered = prefs.getString(ANSWERED, "").orEmpty().split(',').filter { it.isNotEmpty() }
        if (requestId in answered) return false
        prefs.edit().putString(ANSWERED, (answered + requestId).takeLast(KEEP).joinToString(",")).apply()
        return true
    }

    fun budget() = RequestFix.Budget(longs(FIXES), longs(HIGH))

    @Synchronized
    fun record(accuracy: RequestFix.Accuracy, now: Long) {
        val next = budget().record(accuracy, now)
        prefs.edit().putString(FIXES, next.fixes.joinToString(",")).putString(HIGH, next.high.joinToString(",")).apply()
    }

    private fun longs(key: String) = prefs.getString(key, "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }

    private companion object {
        const val ANSWERED = "answered"
        const val FIXES = "fixes"
        const val HIGH = "high"
        const val KEEP = 20
    }
}
