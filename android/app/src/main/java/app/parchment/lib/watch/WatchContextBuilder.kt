package app.parchment.lib.watch

import app.parchment.lib.platform.PlatformSnapshot
import app.parchment.lib.platform.SnapshotPlace
import app.parchment.lib.recents.RecentPlaceEntry
import app.parchment.lib.recents.RecentSearchKind
import app.parchment.lib.recents.RecentSearchEntry
import app.parchment.lib.widgets.LeaveByDestination
import app.parchment.lib.widgets.WidgetFriend
import app.parchment.types.OfflineRegion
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
    appearance: String = "system",
    haptics: Boolean = true,
    upcomingTrips: List<LeaveByDestination> = emptyList(),
    modeTo: (SnapshotPlace) -> String? = { null },
    nowMs: Long = System.currentTimeMillis(),
): WatchContext {
    if (!snapshot.signedIn || user == null) return WatchContext(sentAt = nowMs)
    val frequents = snapshot.frequents
    val favourites = snapshot.places.filter { it.frequentType == null && !it.stop }
    return trimWatchContext(
        WatchContext(
            account = WatchAccount(handle = user.alias ?: user.email, displayName = user.name),
            settings = WatchSettings(units = if (metric) "metric" else "imperial", language = language, appearance = appearance, haptics = haptics),
            frequents = frequents.map { it.toWatchPlace(kind = it.frequentType, name = it.label) },
            favourites = favourites.map { it.toWatchPlace(kind = null, name = it.name) },
            savedStops = snapshot.stops.map { WatchStop(it.id, it.name, lat = it.lat, lng = it.lng) },
            recents = recents,
            friends = friends,
            lastModes = (frequents + favourites).mapNotNull { place -> modeTo(place)?.let { place.id to it } }.toMap(),
            upcomingTrips = upcomingTrips,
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

/** A friend's decrypted position as the watch shows it: plaintext fields only, never a key or a ciphertext. */
data class FriendFix(val handle: String, val name: String, val lat: Double, val lng: Double, val accuracy: Double?, val updatedAt: Long, val hasPicture: Boolean)

/** Friends for the watch, freshest first, with the place the widgets last looked up for each. */
fun watchFriends(fixes: List<FriendFix>, known: List<WidgetFriend>): List<WatchFriend> {
    val places = known.associate { it.handle to it.place }
    return fixes.sortedByDescending { it.updatedAt }.map { fix ->
        WatchFriend(fix.handle, fix.name, fix.lat, fix.lng, fix.accuracy, fix.updatedAt, avatarKey = fix.handle.takeIf { fix.hasPicture }, place = places[fix.handle])
    }
}

/** 13d's recent places and searches, newest first, as the watch's Recents. Ask questions stay on the phone. */
fun watchRecents(places: List<RecentPlaceEntry>, searches: List<RecentSearchEntry>): List<WatchRecent> {
    val placeRows = places.mapNotNull { p ->
        val lat = p.lat ?: return@mapNotNull null
        val lng = p.lng ?: return@mapNotNull null
        p.at to WatchRecent("place", p.title, p.subtitle, lat, lng, path = "/place/${p.id}")
    }
    val searchRows = searches.filter { it.kind != RecentSearchKind.ASK }.map { it.at to WatchRecent("search", it.query, query = it.query) }
    return (placeRows + searchRows).sortedByDescending { it.first }.map { it.second }.take(MAX_RECENTS)
}

/** The phone's saved areas as the watch makes its own packs of them (31l): name and bounds only. */
fun watchOfflineAreas(regions: List<OfflineRegion>): List<WatchOfflineArea> =
    regions.take(MAX_OFFLINE_AREAS).map { WatchOfflineArea(it.id, it.name, it.bounds.west, it.bounds.south, it.bounds.east, it.bounds.north) }

private const val MAX_OFFLINE_AREAS = 20
