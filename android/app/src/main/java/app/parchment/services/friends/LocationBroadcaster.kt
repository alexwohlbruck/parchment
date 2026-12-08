package app.parchment.services.friends

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Location
import android.os.BatteryManager
import android.os.PowerManager
import app.parchment.lib.friends.FriendLocation
import app.parchment.lib.friends.LocationData
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.identity.FriendShare
import app.parchment.lib.identity.FriendShareBinding
import app.parchment.lib.time.isoString
import app.parchment.types.Coordinates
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
    var send: suspend (List<OutgoingLocation>) -> Unit = {}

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
        running && !inFlight && FriendLocation.shouldBroadcast(fix.coordinates, clock(), retryAt, lastTime, lastPosition)

    private suspend fun broadcast() {
        val location = fix ?: return
        val me = sender() ?: return
        if (inFlight) return
        inFlight = true
        try {
            val targets = recipients()
            if (targets.isEmpty()) return mark(location)
            val plaintext = withBattery(location).toJsonText()
            val rows = targets.mapNotNull { target ->
                val sentAt = isoString(clock())
                try {
                    val blob = FriendShare.encrypt(plaintext, me.signingPrivateKey, target.encryptionKey, FriendShareBinding(me.handle, target.handle, sentAt))
                    OutgoingLocation(target.handle, blob, sentAt)
                } catch (_: Exception) {
                    null
                }
            }
            if (rows.isNotEmpty()) send(rows)
            mark(location)
            failures = 0
            retryAt = null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failures += 1
            retryAt = clock() + FriendLocation.backoffMs(failures)
        } finally {
            inFlight = false
        }
    }

    private fun mark(location: LocationData) {
        lastTime = clock()
        lastPosition = location.coordinates
    }

    private fun withBattery(location: LocationData): LocationData {
        val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return location
        val level = battery.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = battery.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return location
        val status = battery.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        return location.copy(battery = level.toDouble() / scale, batteryCharging = charging)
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
        val saving = context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true
        _tier.value = when {
            visible -> SharingTier.Foreground
            still || saving -> SharingTier.Still
            else -> SharingTier.Moving
        }
    }

    private companion object {
        const val STILL_AFTER_MS = 3 * 60_000L
        const val STILL_RADIUS_M = 10.0
    }
}
