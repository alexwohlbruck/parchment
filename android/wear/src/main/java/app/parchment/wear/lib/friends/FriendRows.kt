package app.parchment.wear.lib.friends

import app.parchment.lib.i18n.Translate
import app.parchment.lib.watch.WatchFriend
import app.parchment.lib.widgets.WidgetFriend
import app.parchment.lib.widgets.friendAgo
import app.parchment.lib.widgets.friendRows
import app.parchment.types.Coordinates

/** A position older than this reads as stale (20d's rule). */
const val FRIEND_STALE_MS = 30 * 60_000L

/** Friends sharing with the user, nearest first as 23i's Friends widget orders them, 12 at most. */
fun watchFriendRows(friends: List<WatchFriend>, here: Coordinates?, nowMs: Long): List<Pair<WatchFriend, Double?>> {
    val byHandle = friends.associateBy { it.handle }
    val widget = friends.map { WidgetFriend(it.handle, it.name, "", "", lat = it.lat, lng = it.lng, updatedAtMs = it.updatedAt, place = it.place) }
    return friendRows(widget, here, nowMs).take(MAX_FRIENDS).mapNotNull { row -> byHandle[row.friend.handle]?.let { it to row.meters } }
}

/** *Downtown · 2 mi · 5m ago*, the place and distance dropped when unknown. */
fun friendLine(friend: WatchFriend, meters: Double?, nowMs: Long, distance: (Double) -> String, t: Translate): String {
    val ago = friendAgo(friend.updatedAt, nowMs, t)
    val place = friend.place
    val far = meters?.let(distance)
    return if (place != null && far != null) t("platform.widget.friends.fresh", mapOf("place" to place, "distance" to far, "ago" to ago))
    else listOfNotNull(place, far, ago).joinToString(" · ")
}

fun isStale(friend: WatchFriend, nowMs: Long) = nowMs - friend.updatedAt > FRIEND_STALE_MS

private const val MAX_FRIENDS = 12
