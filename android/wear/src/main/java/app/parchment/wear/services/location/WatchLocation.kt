package app.parchment.wear.services.location

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import androidx.core.content.ContextCompat
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull

data class Here(val lat: Double, val lng: Double)

/** One coarse fix for travel times and plans; never continuous (31 *Budgets*). */
class WatchLocation(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)

    val granted: Boolean
        get() = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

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
    }
}
