package app.parchment.lib.library

import app.parchment.types.Coordinates
import app.parchment.types.Place
import kotlinx.serialization.Serializable

// The web's lib/library/bookmark-fields.ts.

/** The body of `POST /library/bookmarks` (`CreateBookmarkParams`). */
@Serializable
data class CreateBookmarkParams(
    val externalIds: Map<String, String>,
    val name: String,
    val address: String? = null,
    val lat: Double,
    val lng: Double,
    val icon: String? = null,
    val iconPack: String? = null,
    val iconColor: String? = null,
    val frequentType: String? = null,
)

/** What a saved copy of [place] records, once it is known to be saveable. [iconColor] is a theme colour id. */
fun bookmarkFields(place: Place, center: Coordinates, name: String?, iconColor: String): CreateBookmarkParams =
    CreateBookmarkParams(
        externalIds = place.externalIds,
        name = name?.takeIf { it.isNotEmpty() } ?: place.name?.value.orEmpty(),
        address = place.address?.value?.formatted,
        lat = center.lat,
        lng = center.lng,
        icon = place.icon?.icon,
        iconPack = place.icon?.iconPack,
        iconColor = iconColor,
    )
