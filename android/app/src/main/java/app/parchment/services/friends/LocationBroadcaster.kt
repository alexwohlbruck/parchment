package app.parchment.services.friends

import android.content.Context
import android.location.Location
import app.parchment.lib.friends.FriendLocation
import app.parchment.lib.friends.LocationData
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.identity.FriendShare
import app.parchment.lib.identity.FriendShareBinding
import app.parchment.lib.time.isoString
import app.parchment.types.Coordinates
import app.parchment.services.devices.withBattery
import app.parchment.types.BroadcastResult
import app.parchment.types.OutgoingLocation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import app.parchment.ParchmentApp

/** How precise and how often the sharing fixes are: on screen, moving in the background, or still (no GPS). */
enum class SharingTier { Foreground, Moving, Still }

/**
 * The device half of the web's useE2eeLocationBroadcast: takes fixes from the location service, decides when to send by
 * the web's rules, and encrypts the latest fix once per recipient. No fix or key is ever logged.
 */
class LocationBroadcaster(private val context: Context, private val scope: CoroutineScope, private val clock: () -> Long = System::currentTimeMillis) {
    class Recipient(val handle: String, val encryptionKey: ByteArray)

    class Sender(val handle: String, val signingPrivateKey: ByteArray)

    var sender: () -> Sender? = { null }
    var recipients: suspend () -> List<Recipient> = { emptyList() }
    var send: suspend (List<OutgoingLocation>) -> List<BroadcastResult> = { emptyList() }

    /** The server refused because another device is the primary. */
    var onNotPrimary: () -> Unit = {}

    /** A broadcast went out; the device's own report rides on it. */
    var onSent: (LocationData, still: Boolean) -> Unit = { _, _ -> }

    /** The device can be woken for a fix, so a still phone refreshes less (20h *Relaxed cadence*). */
    var pushRoute: () -> Boolean = { false }

    /** Share arrival (31o): the trip a friend was chosen to hear about. */
    var arrival: (String) -> app.parchment.lib.watch.SharedArrival? = { null }

    private val _tier = MutableStateFlow(SharingTier.Foreground)
    val tier: StateFlow<SharingTier> = _tier.asStateFlow()

    @Volatile var running = false
        private set
    private var visible = true
    private var fix: LocationData? = null
    private var lastTime: Long? = null
    private var lastPosition: Coordinates? = null
    private var failures = 0
    private var retryAt: Long? = null
    private var inFlight = false
    private var heartbeat: Job? = null
    private var stillAnchor: Coordinates? = null
    private var stillSince: Long? = null
    private var still = false

    val isStill get() = still

    /** The last fix moved faster than walking pace. */
    val isMoving get() = (fix?.speed ?: 0.0) > MOVING_SPEED

    fun start() {
        if (running) return
        running = true
        heartbeat = scope.launch {
            while (isActive) {
                delay(FriendLocation.HEARTBEAT_MS)
                beat()
            }
        }
        retier()
    }

    fun stop() {
        if (!running) return
        running = false
        heartbeat?.cancel()
        heartbeat = null
        fix = null
        lastTime = null
        lastPosition = null
        failures = 0
        retryAt = null
        stillAnchor = null
        stillSince = null
        still = false
    }

    /** The app came on screen or left it. */
    fun setVisible(visible: Boolean) {
        this.visible = visible
        retier()
    }

    /** After a share changes or keys are trusted: send the latest fix to everyone now. */
    fun broadcastNow() {
        lastTime = null
        lastPosition = null
        if (fix != null) scope.launch { broadcast() }
    }

    /** The latest fix, while sharing runs. */
    val latest: LocationData? get() = fix

    fun onFix(location: Location) {
        if (!running || !location.hasAccuracy()) return
        val next = LocationData(
            lat = location.latitude,
            lng = location.longitude,
            accuracy = location.accuracy.toDouble(),
            altitude = location.takeIf { it.hasAltitude() }?.altitude,
            altitudeAccuracy = location.takeIf { it.hasVerticalAccuracy() }?.verticalAccuracyMeters?.toDouble(),
            heading = location.takeIf { it.hasBearing() }?.bearing?.toDouble(),
            speed = location.takeIf { it.hasSpeed() }?.speed?.toDouble(),
            timestamp = location.time.toDouble(),
        )
        fix = next
        trackStillness(next.coordinates, location.time)
        if (gate(next)) scope.launch { broadcast() }
    }

    private fun beat() {
        val fix = fix ?: return
        if (clock() - fix.timestamp > FriendLocation.MAX_RESEND_FIX_AGE_MS) return
        if (gate(fix)) scope.launch { broadcast() }
    }

    private fun gate(fix: LocationData) =
        running && !inFlight && FriendLocation.shouldBroadcast(fix.coordinates, clock(), retryAt, lastTime, lastPosition, pushRoute())

    private suspend fun broadcast() {
        val location = fix ?: return
        if (inFlight) return
        inFlight = true
        try {
            val targets = recipients()
            if (targets.isEmpty()) return mark(location)
            sendOnce(location, targets)
            mark(location)
            failures = 0
            retryAt = null
            onSent(location, still)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failures += 1
            retryAt = clock() + FriendLocation.backoffMs(failures)
        } finally {
            inFlight = false
        }
    }

    /**
     * One fix to these friends, sealed once each. Answers to a request carry its id. A `not-primary` refusal stops the
     * broadcaster.
     */
    suspend fun sendOnce(location: LocationData, targets: List<Recipient>, requestId: String? = null) {
        val me = sender() ?: return
        val withBattery = withBattery(context, location)
        val rows = targets.mapNotNull { target ->
            val plaintext = withBattery.copy(arrival = arrival(target.handle)).toJsonText()
            val sentAt = isoString(clock())
            try {
                val blob = FriendShare.encrypt(plaintext, me.signingPrivateKey, target.encryptionKey, FriendShareBinding(me.handle, target.handle, sentAt))
                OutgoingLocation(target.handle, blob, sentAt, requestId)
            } catch (_: Exception) {
                null
            }
        }
        if (rows.isEmpty()) return
        if (send(rows).any { it.reason == NOT_PRIMARY }) {
            stop()
            onNotPrimary()
        }
    }

    private fun mark(location: LocationData) {
        lastTime = clock()
        lastPosition = location.coordinates
    }

    /** Still once no fix has left a 10 m circle for 3 minutes; any fix outside it is moving again. */
    private fun trackStillness(position: Coordinates, at: Long) {
        val anchor = stillAnchor
        if (anchor != null && distanceMeters(anchor, position) < STILL_RADIUS_M) {
            val since = stillSince ?: at.also { stillSince = it }
            if (!still && at - since >= STILL_AFTER_MS) {
                still = true
                retier()
            }
        } else {
            stillAnchor = position
            stillSince = at
            if (still) {
                still = false
                retier()
            }
        }
    }

    private fun retier() {
        val saving = (context.applicationContext as ParchmentApp).container.powerStore.saving.value
        _tier.value = when {
            visible -> SharingTier.Foreground
            still || saving -> SharingTier.Still
            else -> SharingTier.Moving
        }
    }

    private companion object {
        const val STILL_AFTER_MS = 3 * 60_000L
        const val STILL_RADIUS_M = 10.0
        const val MOVING_SPEED = 1.0
        const val NOT_PRIMARY = "not-primary"
    }
}
