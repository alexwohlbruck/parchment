package app.parchment.lib.watch

import app.parchment.lib.widgets.LeaveByDestination
import kotlinx.serialization.Serializable

const val WATCH_CONTEXT_VERSION = 1

/** What the phone tells its watch (31a): plaintext only, decrypted on the phone. */
@Serializable
data class WatchContext(
    val version: Int = WATCH_CONTEXT_VERSION,
    val account: WatchAccount? = null,
    val settings: WatchSettings = WatchSettings(),
    val frequents: List<WatchPlace> = emptyList(),
    val favourites: List<WatchPlace> = emptyList(),
    val savedStops: List<WatchStop> = emptyList(),
    val recents: List<WatchRecent> = emptyList(),
    val friends: List<WatchFriend> = emptyList(),
    /** Trip memory (23i): the mode last used per place id. */
    val lastModes: Map<String, String> = emptyMap(),
    /** 23i's saved trips leaving in the next few hours, for Leave by. */
    val upcomingTrips: List<LeaveByDestination> = emptyList(),
    /** The phone's offline areas while *Save on my watch too* is on (31l); the watch fetches their packs itself. */
    val offlineAreas: List<WatchOfflineArea> = emptyList(),
    val sentAt: Long = 0,
    val mapScene: WatchMapScene? = null,
)

@Serializable
data class WatchOfflineArea(val id: String, val name: String, val west: Double, val south: Double, val east: Double, val north: Double)

@Serializable
data class WatchAccount(val handle: String, val displayName: String? = null, val avatarKey: String? = null)

@Serializable
data class WatchSettings(
    val units: String = "metric",
    val language: String? = null,
    val appearance: String = "system",
    val accent: String? = null,
    val haptics: Boolean = true,
) {
    val metric: Boolean get() = units == "metric"
    val light: Boolean get() = appearance == "light"
}

/** A frequent when [kind] is set (`home`, `work`, `school`, `custom`), else a favourite. */
@Serializable
data class WatchPlace(
    val id: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val kind: String? = null,
    val icon: String? = null,
    val colour: String? = null,
    val path: String? = null,
    val collection: String? = null,
)

@Serializable
data class WatchStop(val id: String, val name: String, val feedId: String? = null, val stopId: String? = null, val lat: Double, val lng: Double)

@Serializable
data class WatchRecent(
    val kind: String,
    val title: String,
    val subtitle: String? = null,
    val lat: Double? = null,
    val lng: Double? = null,
    val path: String? = null,
    val query: String? = null,
)

@Serializable
data class WatchFriend(
    val handle: String,
    val name: String,
    val lat: Double,
    val lng: Double,
    val accuracy: Double? = null,
    val updatedAt: Long,
    val avatarKey: String? = null,
    val place: String? = null,
    val battery: Int? = null,
) {
    /** The avatar's image key, as sent on `/parchment/images/<key>`. */
    val avatarImage: String? get() = avatarKey?.let { "avatar-$handle" }
}

/** Sent when the phone uses Ressel. An absent scene on a paired phone means MapLibre. */
@Serializable
data class WatchMapScene(
    val server: String,
    val theme: String,
    val terrain: Boolean,
    val buildings: Boolean,
    val trees: Boolean,
    val shadows: Boolean,
    val places: Boolean = true,
    val roads: Boolean = true,
    val poi: Boolean = true,
    val transit: Boolean = true,
    val indoor: Boolean = true,
)

fun WatchContext.pairedScene(session: WatchSession?): WatchMapScene? {
    val handle = account?.handle ?: return null
    if (session == null || session.handle != handle) return null
    return mapScene?.takeIf { it.server.trimEnd('/') == session.server.trimEnd('/') }
}

/** A standalone watch has its own defaults. Never borrow another account's server or appearance. */
fun WatchContext?.watchScene(session: WatchSession?, defaultServer: String): WatchMapScene? {
    if (this == null) {
        return WatchMapScene(
            server = session?.server ?: defaultServer, theme = "charlotte",
            terrain = true, buildings = true, trees = true, shadows = true,
        )
    }
    if (account == null && session == null) {
        return mapScene?.takeIf { it.server.trimEnd('/') == defaultServer.trimEnd('/') }
    }
    return pairedScene(session)
}
