package app.parchment.wear.lib.library

import app.parchment.lib.library.frequentChipMeta
import app.parchment.lib.library.frequentRank
import app.parchment.lib.library.isSavedStopIcon
import app.parchment.lib.place.savedPlaceId
import app.parchment.lib.watch.WatchAccount
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchRecent
import app.parchment.lib.watch.WatchSettings
import app.parchment.lib.watch.WatchStop
import app.parchment.types.Bookmark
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
        fetchedAt = nowMs,
    )
}

private fun Bookmark.toWatchPlace(name: String, kind: String?) =
    WatchPlace(id, name, lat, lng, kind = kind?.ifEmpty { null }, path = savedPlaceId(externalIds)?.let { "/place/$it" })

/**
 * What every screen reads. The server's rows lead and the phone adds only what it alone can open: encrypted
 * collections, friends, synced recents and upcoming trips. Recents opened on this watch come first.
 */
fun mergeContexts(phone: WatchContext?, server: ServerLibrary?, watchRecents: List<WatchRecent>): WatchContext? {
    if (phone == null && server == null) return null
    val base = phone ?: WatchContext()
    if (server == null) return base.copy(recents = mergeRecents(watchRecents, base.recents))
    return base.copy(
        account = server.account ?: base.account,
        settings = base.settings.copy(
            units = server.settings.units,
            language = server.settings.language ?: base.settings.language,
            haptics = server.settings.haptics,
        ),
        frequents = server.frequents,
        favourites = server.favourites + base.favourites.filter { place -> server.favourites.none { it.id == place.id } },
        savedStops = server.savedStops + base.savedStops.filter { stop -> server.savedStops.none { it.id == stop.id } },
        recents = mergeRecents(watchRecents, base.recents),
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
