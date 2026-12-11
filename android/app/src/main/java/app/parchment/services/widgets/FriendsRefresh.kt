package app.parchment.services.widgets

import app.parchment.AppContainer
import app.parchment.lib.friends.peopleColorName
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.identity.nameInitials
import app.parchment.lib.widgets.WidgetFriend

/** The Friends and Around you widgets' side of the refresh job (23i): friends' positions, where they are, and their pictures. */
object FriendsRefresh {
    private const val MAX_AGE_MS = 5 * 60_000L
    /** Further than this from where their place was looked up, a friend's place is looked up again. */
    private const val MOVED_M = 300.0
    private const val AVATAR_SIDE = 180

    suspend fun refresh(container: AppContainer, nowMs: Long) {
        val cache = container.widgetStore.cache()
        if (cache.friendsAtMs?.let { nowMs - it < MAX_AGE_MS } == true) return
        val store = container.friendLocationsStore
        store.hydrate()
        WidgetTransit.attempt { store.fetch() }
        val previous = cache.friends.associateBy { it.handle }
        val friends = store.positions.value.values.map { position ->
            val point = position.location.coordinates
            val before = previous[position.friendHandle]
            val place = before?.takeIf { distanceMeters(it.coordinates, point) < MOVED_M }?.place
                ?: WidgetTransit.attempt { container.placeService.reverseGeocode(point) }?.address?.value?.let { it.neighborhood ?: it.locality }
            val picture = container.friendsStore.byHandle(position.friendHandle)?.friendPicture ?: position.friendPicture
            WidgetFriend(
                handle = position.friendHandle,
                name = position.displayName,
                initials = nameInitials(position.displayName),
                color = peopleColorName(position.friendHandle),
                avatar = before?.avatar ?: WidgetPictures.save(container, picture, "friend-${position.friendHandle}.jpg", AVATAR_SIDE),
                lat = point.lat,
                lng = point.lng,
                updatedAtMs = position.updatedAt,
                place = place,
            )
        }.sortedBy { it.name }
        container.widgetStore.update { it.copy(friends = friends, friendsAtMs = nowMs) }
    }
}
