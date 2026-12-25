package app.parchment.services.car

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.os.SystemClock
import app.parchment.lib.guidance.Fix
import app.parchment.lib.location.FixGate
import app.parchment.lib.location.TrackedPosition
import app.parchment.lib.location.moved
import app.parchment.services.system.hasLocationPermission
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The car's filtered position, [atMs] its wall-clock time. */
data class CarMotion(val track: TrackedPosition, val atMs: Long) {
    val position: Coordinates get() = track.position
    val speed: Double get() = track.speed
    val heading: Double? get() = track.heading
}

/**
 * Where the car is, kept current while a car screen is showing. Every fix, the phone's and the car's own, passes the
 * [FixGate] first, so a stray fix never moves the car; fixes lost in a tunnel are dead-reckoned by [coast].
 */
class CarLocation(private val context: Context) {
    private val fix = MutableStateFlow(lastKnown())
    private val moving = MutableStateFlow<CarMotion?>(null)
    private val gate = FixGate()
    private var watchers = 0
    private var fixAt = Double.NEGATIVE_INFINITY
    private val listener = LocationListener(::receive)

    val position: StateFlow<Coordinates?> = fix.asStateFlow()

    /** Each accepted fix, filtered, and the dead-reckoned estimate while fixes are lost, for the free-roam map. */
    val motion: StateFlow<CarMotion?> = moving.asStateFlow()

    val permitted: Boolean get() = hasLocationPermission(context)

    /** Starts updates for one car screen; the returned handle stops them once every screen has let go. */
    @SuppressLint("MissingPermission")
    fun watch(): AutoCloseable {
        if (watchers++ == 0) {
            // Where the car was when the screen went away says nothing about where dead reckoning would have it now.
            gate.reset()
            moving.value = null
            start()
        }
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

    /** A fix from the car's own GNSS, which goes through the same gate as the phone's. */
    fun receive(location: Location) {
        val t = location.elapsedRealtimeNanos.takeIf { it > 0 }?.let { it / 1e9 } ?: elapsedSec()
        val verdict = gate.push(
            Fix(
                t = t,
                position = Coordinates(location.latitude, location.longitude),
                accuracy = if (location.hasAccuracy()) location.accuracy.toDouble() else UNKNOWN_ACCURACY,
                speed = if (location.hasSpeed()) location.speed.toDouble() else null,
                heading = if (location.hasBearing() && location.hasSpeed()) location.bearing.toDouble() else null,
            ),
        )
        if (!verdict.moved) return
        fixAt = t
        publish(t)
    }

    /** The car's speedometer, which keeps the dead-reckoned speed true through a tunnel. */
    fun receiveSpeed(speed: Double) = gate.pushSpeed(elapsedSec(), speed)

    fun receiveCompass(bearing: Double) = gate.pushCompass(bearing)

    /** Dead reckoning has the car on a street: it goes on along that street rather than straight ahead. */
    fun follow(track: TrackedPosition, position: Coordinates, bearing: Double) {
        if (track.estimated) gate.follow(track.t, position, bearing)
    }

    /** Carries the car on at its last speed and course once fixes are overdue; called about once a second. */
    fun coast() {
        val now = elapsedSec()
        if (moving.value == null || now - fixAt < COAST_AFTER_SEC) return
        publish(now)
    }

    private fun publish(t: Double) {
        val track = gate.estimate(t) ?: return
        fix.value = track.position
        moving.value = CarMotion(track, System.currentTimeMillis() - ((elapsedSec() - t) * 1000).toLong())
    }

    @SuppressLint("MissingPermission")
    private fun start() {
        if (fix.value == null) fix.value = lastKnown()
        if (!permitted) return
        val manager = manager ?: return
        // The fused provider alone: the network provider's cell and Wi-Fi fixes land hundreds of metres off.
        val provider = if (manager.hasProvider(LocationManager.FUSED_PROVIDER)) LocationManager.FUSED_PROVIDER else LocationManager.GPS_PROVIDER
        val request = LocationRequest.Builder(INTERVAL_MS)
            .setQuality(LocationRequest.QUALITY_HIGH_ACCURACY)
            .setMinUpdateIntervalMillis(INTERVAL_MS)
            .setMaxUpdateDelayMillis(0)
            .build()
        runCatching { manager.requestLocationUpdates(provider, request, context.mainExecutor, listener) }
    }

    private val manager get() = context.getSystemService(LocationManager::class.java)

    private fun lastKnown() = lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) }

    private companion object {
        const val INTERVAL_MS = 1_000L
        const val COAST_AFTER_SEC = 1.5
        const val UNKNOWN_ACCURACY = 50.0
    }
}

private fun elapsedSec() = SystemClock.elapsedRealtimeNanos() / 1e9
