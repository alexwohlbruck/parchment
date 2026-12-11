package app.parchment.lib.friends

import app.parchment.lib.geo.haversineMeters
import app.parchment.types.Coordinates
import kotlin.math.min
import kotlin.math.pow

// The web's lib/friends/friend-location.ts: staleness, sample order and the broadcaster's timing rules.

object FriendLocation {
    const val MIN_BROADCAST_INTERVAL_MS = 2_000L
    const val MIN_BROADCAST_DISTANCE_M = 3.0
    const val STATIONARY_REFRESH_MS = 5 * 60_000L

    /** With a push route a still phone refreshes less, since a friend can ask for a fix (20h *Relaxed cadence*). */
    const val RELAXED_STATIONARY_REFRESH_MS = 15 * 60_000L

    /** The still tier's interval, without and with a push route. */
    const val STILL_INTERVAL_MS = 60_000L
    const val RELAXED_STILL_INTERVAL_MS = 300_000L
    const val HEARTBEAT_MS = 60_000L
    const val MAX_RESEND_FIX_AGE_MS = 30 * 60_000L
    const val MAX_BROADCAST_BACKOFF_MS = 5 * 60_000L

    /** Twice the relaxed refresh, read by every viewer. */
    const val STALE_AFTER_MS = 30 * 60_000L

    fun stationaryRefreshMs(pushRoute: Boolean) = if (pushRoute) RELAXED_STATIONARY_REFRESH_MS else STATIONARY_REFRESH_MS

    fun stillIntervalMs(pushRoute: Boolean) = if (pushRoute) RELAXED_STILL_INTERVAL_MS else STILL_INTERVAL_MS

    fun isStale(updatedAt: Long, now: Long) = now - updatedAt > STALE_AFTER_MS

    /** Equal counts as newer, so a replayed push of the same sample still applies. */
    fun isNewerSample(existing: Long?, incoming: Long) = existing == null || incoming >= existing

    fun backoffMs(failures: Int): Long =
        if (failures <= 0) 0 else min(MAX_BROADCAST_BACKOFF_MS, (MIN_BROADCAST_INTERVAL_MS * 2.0.pow(failures)).toLong())

    /** `shouldBroadcast` without its in-flight and enabled checks. */
    fun shouldBroadcast(fix: Coordinates, now: Long, retryAt: Long?, lastTime: Long?, lastPosition: Coordinates?, pushRoute: Boolean = false): Boolean {
        if (retryAt != null && now < retryAt) return false
        if (lastTime == null || lastPosition == null) return true
        val elapsed = now - lastTime
        if (elapsed < MIN_BROADCAST_INTERVAL_MS) return false
        if (elapsed >= stationaryRefreshMs(pushRoute)) return true
        return haversineMeters(lastPosition.lat, lastPosition.lng, fix.lat, fix.lng) >= MIN_BROADCAST_DISTANCE_M
    }
}
