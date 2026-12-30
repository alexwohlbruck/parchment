package app.parchment.lib.watch

import app.parchment.lib.i18n.Translate
import kotlin.math.abs
import kotlinx.serialization.Serializable

/**
 * Share arrival (31o): who hears that the user is on the way, to where and when. The watch only asks; the phone shares
 * through its own location sharing, so the watch never tracks or sends location for it. Times are epoch ms.
 */
@Serializable
data class WatchArrival(
    val handles: List<String>,
    val destination: String,
    val arrivesAt: Long,
    val state: State = State.onTheWay,
    val sentAt: Long,
) {
    @Serializable
    enum class State { onTheWay, arrived, cancelled }

    /** Held while the phone is out of reach, a request is dropped once it would mislead. */
    fun isStale(nowMs: Long): Boolean = when (state) {
        State.onTheWay -> nowMs >= arrivesAt
        State.arrived, State.cancelled -> nowMs - sentAt > ENDED_SHELF_LIFE_MS
    }

    /** The next request for a trip already shared: a moved arrival time, arrival, or the end. */
    fun next(arrivesAt: Long, arrived: Boolean, active: Boolean, nowMs: Long): WatchArrival? {
        if (state != State.onTheWay) return null
        return when {
            arrived -> copy(state = State.arrived, arrivesAt = nowMs, sentAt = nowMs)
            !active -> copy(state = State.cancelled, sentAt = nowMs)
            abs(arrivesAt - this.arrivesAt) >= UPDATE_THRESHOLD_MS -> copy(arrivesAt = arrivesAt, sentAt = nowMs)
            else -> null
        }
    }

    companion object {
        const val ENDED_SHELF_LIFE_MS = 15 * 60_000L
        const val UPDATE_THRESHOLD_MS = 2 * 60_000L
    }
}

/** The `arrival` field of a shared location, as a friend's app reads it. */
data class SharedArrival(val destination: String, val arrivesAt: Long, val arrived: Boolean)

/** How a friend's shared arrival reads where their location shows. */
object FriendArrival {
    const val ARRIVED_SHOWN_FOR_MS = 10 * 60_000L
    const val OVERDUE_AFTER_MS = 15 * 60_000L

    fun text(arrival: SharedArrival?, name: String, nowMs: Long, t: Translate, clock: (Long) -> String): String? {
        arrival ?: return null
        if (arrival.arrived) return if (nowMs - arrival.arrivesAt <= ARRIVED_SHOWN_FOR_MS) t("friends.arrival.arrived", mapOf("name" to name)) else null
        if (nowMs - arrival.arrivesAt > OVERDUE_AFTER_MS) return null
        return t("friends.arrival.onTheWay", mapOf("name" to name, "time" to clock(arrival.arrivesAt)))
    }
}
