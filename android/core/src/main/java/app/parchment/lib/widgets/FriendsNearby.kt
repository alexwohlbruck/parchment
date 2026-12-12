package app.parchment.lib.widgets

import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.i18n.Translate
import app.parchment.types.Coordinates
import kotlinx.serialization.Serializable

/** A friend sharing their location, as the widgets see them. [color] is their people colour's palette name. */
@Serializable
data class WidgetFriend(
    val handle: String,
    val name: String,
    val initials: String,
    val color: String,
    val avatar: String? = null,
    val lat: Double,
    val lng: Double,
    val updatedAtMs: Long,
    /** The neighbourhood or town they're in. */
    val place: String? = null,
) {
    val coordinates get() = Coordinates(lat, lng)

    /** Their Lookout page. */
    val path get() = "/lookout/friend/$handle"
}

data class FriendRow(val friend: WidgetFriend, val meters: Double?)

/** Positions older than this aren't shown at all. */
const val FRIEND_FORGET_AFTER_MS = 24 * 3_600_000L
private const val WALK_SPEED = 1.3
private const val CITY_SPEED = 9.0
private const val WALK_LIMIT_M = 2_000.0

/** Nearest first with a fix, else the freshest first; positions older than a day left out. */
fun friendRows(friends: List<WidgetFriend>, here: Coordinates?, nowMs: Long): List<FriendRow> {
    val rows = friends.filter { nowMs - it.updatedAtMs < FRIEND_FORGET_AFTER_MS }.map { FriendRow(it, here?.let { h -> distanceMeters(it.coordinates, h) }) }
    return if (here == null) rows.sortedByDescending { it.friend.updatedAtMs } else rows.sortedBy { it.meters }
}

/** Roughly how long to reach them, in seconds: a walk when close, a trip across town otherwise. */
fun friendAwaySeconds(meters: Double) = maxOf(60.0, meters / if (meters < WALK_LIMIT_M) WALK_SPEED else CITY_SPEED)

/** "5m ago", from the shared `general.timeAgo.*` words. */
fun friendAgo(updatedAtMs: Long, nowMs: Long, t: Translate): String {
    val minutes = (nowMs - updatedAtMs) / 60_000
    return when {
        minutes < 1 -> t("general.timeAgo.justNow")
        minutes < 60 -> t("general.timeAgo.minutesAgo", mapOf("n" to "$minutes"))
        minutes < 24 * 60 -> t("general.timeAgo.hoursAgo", mapOf("n" to "${minutes / 60}"))
        else -> t("general.timeAgo.daysAgo", mapOf("n" to "${minutes / (24 * 60)}"))
    }
}
