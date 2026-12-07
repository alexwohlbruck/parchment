package app.parchment.lib.library

import app.parchment.lib.place.savedPlaceId
import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.Bookmark
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import app.parchment.types.PlaceIcon

/** What a saved place already knows, so the place view paints its name, icon and pin at once. */
fun savedPlaceSeed(externalIds: Map<String, String>, name: String, address: String?, lat: Double, lng: Double, icon: String, iconPack: String): Place? {
    val id = savedPlaceId(externalIds) ?: return null
    fun <T> local(value: T) = AttributedValue(value, "local")
    return Place(
        id = id,
        externalIds = externalIds,
        name = name.takeIf { it.isNotEmpty() }?.let { local<String?>(it) },
        address = address?.let { local(Address(formatted = it)) },
        geometry = local(PlaceGeometry(type = "point", center = Coordinates(lat, lng))),
        icon = PlaceIcon(icon = icon, iconPack = iconPack),
    )
}

fun bookmarkSeed(bookmark: Bookmark): Place? =
    savedPlaceSeed(bookmark.externalIds, bookmark.name, bookmark.address, bookmark.lat, bookmark.lng, bookmark.icon, bookmark.iconPack)
