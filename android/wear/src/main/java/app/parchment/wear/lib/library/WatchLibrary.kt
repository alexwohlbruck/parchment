package app.parchment.wear.lib.library

import app.parchment.lib.library.frequentChipMeta
import app.parchment.lib.library.frequentRank
import app.parchment.lib.library.isSavedStopIcon
import app.parchment.lib.place.savedPlaceId
import app.parchment.lib.watch.WatchAccount
import app.parchment.lib.watch.WatchCollection
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchFriend
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchRecent
import app.parchment.lib.watch.WatchSettings
import app.parchment.lib.watch.WatchStop
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.CollectionRole
import kotlinx.serialization.Serializable

const val WATCH_RECENTS_MAX = 20

/** What the watch fetched for itself (31j): the account, synced settings and the Library's plaintext places. */
@Serializable
data class ServerLibrary(
    val account: WatchAccount? = null,
    val settings: WatchSettings = WatchSettings(),
    val frequents: List<WatchPlace> = emptyList(),
    val favourites: List<WatchPlace> = emptyList(),
    val savedStops: List<WatchStop> = emptyList(),
    val collections: List<WatchCollection> = emptyList(),
    val fetchedAt: Long = 0,
)

/** `GET /users/me/preferences`, as far as the watch reads it. */
@Serializable
data class SyncedPreferences(val language: String? = null, val unitSystem: String? = null, val navigation: Navigation? = null) {
    @Serializable
    data class Navigation(val guidance: Guidance? = null)

    @Serializable
    data class Guidance(val watchHaptics: Boolean? = null)
}

/** [frequents] and [bookmarks] are `GET /library/bookmarks/frequents` and `GET /library/bookmarks`; [label] translates a frequent type. */
fun serverLibrary(
    account: WatchAccount?,
    frequents: List<Bookmark>,
    bookmarks: List<Bookmark>,
    preferences: SyncedPreferences?,
    label: (String) -> String,
    nowMs: Long,
    collections: List<WatchCollection> = emptyList(),
): ServerLibrary {
    val saved = bookmarks.filter { it.frequentType.isNullOrEmpty() }
    return ServerLibrary(
        account = account,
        settings = WatchSettings(
            units = if (preferences?.unitSystem == "imperial") "imperial" else "metric",
            language = preferences?.language,
            haptics = preferences?.navigation?.guidance?.watchHaptics ?: true,
        ),
        frequents = frequents.sortedBy { frequentRank(it.frequentType) }.map { bookmark ->
            bookmark.toWatchPlace(frequentChipMeta(bookmark).labelKey?.let(label) ?: bookmark.name, bookmark.frequentType)
        },
        favourites = saved.filterNot { isSavedStopIcon(it.icon) }.map { it.toWatchPlace(it.name, null) },
        savedStops = saved.filter { isSavedStopIcon(it.icon) }.map { WatchStop(it.id, it.name, lat = it.lat, lng = it.lng) },
        collections = collections,
        fetchedAt = nowMs,
    )
}

/**
 * [owned] filled from [bookmarks] (each lists its `collectionIds`), then [shared] with the places `GET /library/collections/:id`
 * gave each in [sharedPlaces]. Private and archived collections are left to the phone (31m), as are any without a name.
 */
fun watchCollections(owned: List<Collection>, shared: List<Collection>, bookmarks: List<Bookmark>, sharedPlaces: Map<String, List<Bookmark>>): List<WatchCollection> {
    fun Collection.readable() = !isPrivate && archivedAt == null && !name.isNullOrBlank()
    val mine = owned.filter { it.readable() }.map { collection ->
        WatchCollection(collection.id, collection.name!!, bookmarks.filter { collection.id in it.collectionIds.orEmpty() }.map { it.toWatchPlace(it.name, it.frequentType) })
    }
    val theirs = shared.filter { it.readable() }.map { collection ->
        WatchCollection(
            collection.id, collection.name!!, sharedPlaces[collection.id].orEmpty().map { it.toWatchPlace(it.name, null) },
            sharedBy = collection.senderHandle?.substringBefore('@'),
            writable = collection.role == CollectionRole.EDITOR,
        )
    }
    return (mine + theirs).filter { it.places.isNotEmpty() }
}

private fun Bookmark.toWatchPlace(name: String, kind: String?) =
    WatchPlace(id, name, lat, lng, kind = kind?.ifEmpty { null }, path = savedPlaceId(externalIds)?.let { "/place/$it" })

/** What 31m's keys opened on the watch, standing in for what the phone would send. */
data class PrivateData(
    val friends: List<WatchFriend>? = null,
    val places: List<WatchPlace> = emptyList(),
    val recents: List<WatchRecent> = emptyList(),
)

/**
 * What every screen reads. The server's rows lead and the phone adds only what it alone can open: encrypted
 * collections, friends, synced recents and upcoming trips; with 31m's keys the watch's own [opened] stand in. Recents
 * opened on this watch come first.
 */
fun mergeContexts(phone: WatchContext?, server: ServerLibrary?, watchRecents: List<WatchRecent>, opened: PrivateData = PrivateData()): WatchContext? {
    if (phone == null && server == null) return null
    val base = phone ?: WatchContext()
    val synced = opened.recents.ifEmpty { base.recents }
    val friends = opened.friends ?: base.friends
    fun List<WatchPlace>.plusPrivate() = this + opened.places.filter { place -> none { it.id == place.id } }
    if (server == null) return base.copy(recents = mergeRecents(watchRecents, synced), friends = friends, favourites = base.favourites.plusPrivate())
    return base.copy(
        account = server.account ?: base.account,
        settings = base.settings.copy(
            units = server.settings.units,
            language = server.settings.language ?: base.settings.language,
            haptics = server.settings.haptics,
        ),
        frequents = server.frequents,
        favourites = (server.favourites + base.favourites.filter { place -> server.favourites.none { it.id == place.id } }).plusPrivate(),
        savedStops = server.savedStops + base.savedStops.filter { stop -> server.savedStops.none { it.id == stop.id } },
        recents = mergeRecents(watchRecents, synced),
        friends = friends,
    )
}

/** This watch's recents, then the phone's, without repeating a place or a search. */
fun mergeRecents(watch: List<WatchRecent>, phone: List<WatchRecent>): List<WatchRecent> =
    (watch + phone).distinctBy(::recentKey).take(WATCH_RECENTS_MAX)

/** [recent] at the top of this watch's list, replacing an older copy, capped at [WATCH_RECENTS_MAX]. */
fun withRecent(recents: List<WatchRecent>, recent: WatchRecent): List<WatchRecent> =
    (listOf(recent) + recents.filterNot { recentKey(it) == recentKey(recent) }).take(WATCH_RECENTS_MAX)

private fun recentKey(recent: WatchRecent): String =
    if (recent.kind == "search") "search:${(recent.query ?: recent.title).lowercase()}" else "place:${recent.path ?: "${recent.title}@${recent.lat},${recent.lng}"}"
