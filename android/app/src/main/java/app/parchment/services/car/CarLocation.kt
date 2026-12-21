package app.parchment.services.car

import android.annotation.SuppressLint
import android.content.Context
import android.location.LocationListener
import android.location.LocationManager
import app.parchment.services.system.hasLocationPermission
import app.parchment.services.system.lastKnownLocation
import app.parchment.lib.car.courseBetween
import app.parchment.types.Coordinates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A fix as the car moves: [speed] in m/s and [heading] in degrees when the provider knows them; [atMs] when it came. */
data class CarMotion(val position: Coordinates, val speed: Double?, val heading: Double?, val accuracy: Double, val atMs: Long)

/** Where the car is, kept current while a car screen is showing, so the car never waits on a stale last-known fix. */
class CarLocation(private val context: Context) {
    private val fix = MutableStateFlow(lastKnown())
    private val moving = MutableStateFlow<CarMotion?>(null)
    private var watchers = 0
    private val listener = LocationListener { location ->
        val at = Coordinates(location.latitude, location.longitude)
        val now = System.currentTimeMillis()
        val derived = moving.value?.let { last -> courseBetween(last.position, last.atMs / 1000.0, at, now / 1000.0) }
        fix.value = at
        moving.value = CarMotion(
            at,
            if (location.hasSpeed()) location.speed.toDouble() else derived?.first,
            if (location.hasBearing()) location.bearing.toDouble() else derived?.second,
            location.accuracy.toDouble(), now,
        )
    }

    val position: StateFlow<Coordinates?> = fix.asStateFlow()

    /** Each live fix with its speed and course, for the map's free-roam camera. */
    val motion: StateFlow<CarMotion?> = moving.asStateFlow()

    val permitted: Boolean get() = hasLocationPermission(context)

    /** Starts updates for one car screen; the returned handle stops them once every screen has let go. */
    @SuppressLint("MissingPermission")
    fun watch(): AutoCloseable {
        if (watchers++ == 0) start()
        var closed = false
        return AutoCloseable {
            if (closed) return@AutoCloseable
            closed = true
            if (--watchers == 0) manager?.removeUpdates(listener)
        }
    }

    /** Picks up a fix once permission arrives mid-session. */
    fun retry() {
        if (watchers == 0) return
        manager?.removeUpdates(listener)
        start()
    }

    @SuppressLint("MissingPermission")
    private fun start() {
        if (fix.value == null) fix.value = lastKnown()
        if (!permitted) return
        val manager = manager ?: return
        // Disabled providers too, so turning location on mid-drive starts the fixes without a restart.
        PROVIDERS.filter { it in manager.allProviders }.forEach { provider ->
            runCatching { manager.requestLocationUpdates(provider, INTERVAL_MS, 0f, listener, context.mainLooper) }
        }
    }

    private val manager get() = context.getSystemService(LocationManager::class.java)

    private fun lastKnown() = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }

    private companion object {
        val PROVIDERS = listOf(LocationManager.FUSED_PROVIDER, LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)
        const val INTERVAL_MS = 1_000L
    }
}
