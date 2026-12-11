package app.parchment.components.location

import android.annotation.SuppressLint
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.parchment.services.system.hasLocationPermission
import app.parchment.services.system.lastKnownLocation

private const val INTERVAL_MS = 2_000L

/** The device's fix, kept current while on screen; null without permission or until the first fix. */
@SuppressLint("MissingPermission")
@Composable
fun rememberLiveLocation(): Location? {
    val context = LocalContext.current
    var fix by remember { mutableStateOf(lastKnownLocation(context)) }
    DisposableEffect(context) {
        val manager = context.getSystemService(LocationManager::class.java)
        val provider = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
            .firstOrNull { runCatching { manager?.isProviderEnabled(it) == true }.getOrDefault(false) }
        val listener = LocationListener { fix = it }
        if (manager != null && provider != null && hasLocationPermission(context)) {
            runCatching { manager.requestLocationUpdates(provider, INTERVAL_MS, 0f, listener, context.mainLooper) }
        }
        onDispose { manager?.removeUpdates(listener) }
    }
    return fix
}
