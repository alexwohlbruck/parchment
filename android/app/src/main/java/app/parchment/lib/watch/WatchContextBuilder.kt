package app.parchment.lib.watch

import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.types.User

const val WATCH_CONTEXT_MAX_BYTES = 48 * 1024
private const val MAX_FRIENDS = 12
private const val MAX_FAVOURITES = 24
private const val MAX_RECENTS = 10

/** The context for the watch from what the phone has decrypted; [modeTo] is trip memory's last mode to a place. */
fun buildWatchContext(
    snapshot: PlatformSnapshot,
    user: User?,
    metric: Boolean,
    language: String?,
    friends: List<WatchFriend> = emptyList(),
    recents: List<WatchRecent> = emptyList(),
    modeTo: (SnapshotPlace) -> String? = { null },
    nowMs: Long = System.currentTimeMillis(),
): WatchContext {
    if (!snapshot.signedIn || user == null) return WatchContext(sentAt = nowMs)
    val frequents = snapshot.frequents
    val favourites = snapshot.places.filter { it.frequentType == null && !it.stop }
    return trimWatchContext(
        WatchContext(
            account = WatchAccount(handle = user.alias ?: user.email, displayName = user.name),
            settings = WatchSettings(units = if (metric) "metric" else "imperial", language = language),
            frequents = frequents.map { it.toWatchPlace(kind = it.frequentType, name = it.label) },
            favourites = favourites.map { it.toWatchPlace(kind = null, name = it.name) },
            savedStops = snapshot.stops.map { WatchStop(it.id, it.name, lat = it.lat, lng = it.lng) },
            recents = recents,
            friends = friends,
            lastModes = (frequents + favourites).mapNotNull { place -> modeTo(place)?.let { place.id to it } }.toMap(),
            sentAt = nowMs,
        ),
    )
}

private fun SnapshotPlace.toWatchPlace(kind: String?, name: String) = WatchPlace(id, name, lat, lng, kind = kind, path = path)

/** Caps the lists, then trims friends, favourites and recents from the end until the JSON fits [maxBytes]. */
fun trimWatchContext(context: WatchContext, maxBytes: Int = WATCH_CONTEXT_MAX_BYTES): WatchContext {
    var trimmed = context.copy(
        friends = context.friends.take(MAX_FRIENDS),
        favourites = context.favourites.take(MAX_FAVOURITES),
        recents = context.recents.take(MAX_RECENTS),
    )
    while (WatchCodec.context(trimmed).size > maxBytes) {
        trimmed = when {
            trimmed.friends.isNotEmpty() -> trimmed.copy(friends = trimmed.friends.dropLast(1))
            trimmed.favourites.isNotEmpty() -> trimmed.copy(favourites = trimmed.favourites.dropLast(1))
            trimmed.recents.isNotEmpty() -> trimmed.copy(recents = trimmed.recents.dropLast(1))
            else -> return trimmed
        }
    }
    return trimmed
}
