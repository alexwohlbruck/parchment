package app.parchment.views.debug

import app.parchment.AppContainer
import app.parchment.lib.watch.WatchAccount
import app.parchment.lib.watch.WatchContext
import app.parchment.lib.watch.WatchFriend
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchRecent
import app.parchment.lib.watch.WatchSettings
import app.parchment.lib.watch.WatchStop

/**
 * `--es watch-fixture <name>`: a fixed context sent to the paired watch in place of the Library's, so the watch can be
 * shot without an account. `home` is Grand Central with the widget fixture's places; `signed-out` sends an empty one.
 */
object WatchFixture {
    fun install(container: AppContainer, name: String) {
        val now = System.currentTimeMillis()
        val context = when (name) {
            "signed-out" -> WatchContext(sentAt = now)
            else -> WatchContext(
                account = WatchAccount("ada", "Ada Lovelace"),
                settings = WatchSettings(units = "imperial"),
                frequents = listOf(
                    WatchPlace("home", "Home", 40.7306, -73.9866, kind = "home"),
                    WatchPlace("work", "Work", 40.7484, -73.9857, kind = "work"),
                ),
                favourites = listOf(
                    WatchPlace("gct", "Grand Central Terminal", 40.7527, -73.9772, collection = "Saved"),
                    WatchPlace("bryant", "Bryant Park", 40.7536, -73.9832, collection = "Saved"),
                ),
                savedStops = listOf(WatchStop("stop-gct", "Grand Central–42 St", lat = 40.7527, lng = -73.9772)),
                recents = listOf(WatchRecent("search", "coffee", query = "coffee")),
                friends = listOf(WatchFriend("grace", "Grace Hopper", 40.7580, -73.9855, updatedAt = now - 4 * 60_000, place = "Midtown")),
                lastModes = mapOf("home" to "transit"),
                sentAt = now,
            )
        }
        container.watchLink.useFixture(context)
    }
}
