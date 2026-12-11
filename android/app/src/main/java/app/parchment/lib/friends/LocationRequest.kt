package app.parchment.lib.friends

import app.parchment.lib.identity.Handle
import app.parchment.lib.time.parseIsoMillis
import kotlinx.serialization.Serializable

/** `POST /location/e2ee/request`'s answer. */
@Serializable
data class RequestAnswer(
    val status: String,
    val requestId: String? = null,
    val requestedAt: String,
    val expiresAt: String,
    val retryAfter: Double? = null,
) {
    val requestedMs get() = parseIsoMillis(requestedAt)
    val expiresMs get() = parseIsoMillis(expiresAt)
}

// The web's lib/friends/location-request.ts: when a viewer asks for a fix and how long "Updating…" shows.

object LocationRequest {
    const val FRESH_MS = 60_000L
    const val TIMEOUT_MS = 20_000L
    const val LIVE_INTERVAL_MS = 45_000L
    const val LIVE_MAX_MS = 5 * 60_000L

    /** Opening a friend asks for a fix unless the one shown is under a minute old. */
    fun shouldRequest(lastFixAt: Long?, now: Long) = lastFixAt == null || now - lastFixAt >= FRESH_MS

    /** Only an answer that waits on a device means "Updating…". */
    fun isWaiting(status: String) = status == "requested" || status == "pending"

    /** From a waiting answer until a fix newer than the request lands or the request expires. */
    fun isUpdating(pending: RequestAnswer?, lastFixAt: Long?, now: Long): Boolean {
        pending ?: return false
        val expires = pending.expiresMs ?: return false
        if (now >= expires) return false
        val requested = pending.requestedMs ?: return true
        return lastFixAt == null || lastFixAt < requested
    }

    /** Live mode runs until 5 min pass without an interaction. */
    fun isLiveActive(lastInteraction: Long, now: Long) = now - lastInteraction < LIVE_MAX_MS

    /** 20h-d: a friend who lets others check only on request is drawn only while their page is open. */
    fun isOnMap(handle: String, onRequest: Boolean, revealed: String?) = !onRequest || (revealed != null && Handle.same(revealed, handle))
}
