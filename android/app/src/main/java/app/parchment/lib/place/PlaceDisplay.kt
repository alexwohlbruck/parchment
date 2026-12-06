package app.parchment.lib.place

import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.lib.search.getSearchResultName
import app.parchment.lib.text.capitalize
import app.parchment.types.Place
import java.time.Instant

// `placeToDisplay` from the web's services/place/place-display.ts, the record every place row draws from.

enum class OpenState { Open, Closed }

/** What a place row shows. A null field draws no line. */
data class PlaceDisplay(
    val id: String?,
    val title: String,
    val icon: String,
    val iconPack: String,
    /** The category's CSS colour. */
    val customColor: String,
    val imageUrl: String?,
    val placeType: String?,
    val address: String?,
    val summary: String?,
    val phone: String?,
    /** 0–5, scaled from the stored 0–1. */
    val rating: Double?,
    val reviewCount: Double?,
    val openState: OpenState?,
    val hoursText: String?,
)

/** Types with nothing to say as a subtitle. */
private val UNINFORMATIVE_PLACE_TYPES = setOf("place", "poi", "Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area")

/** [categoryColor] resolves a category id to its CSS colour in the current theme. */
fun placeToDisplay(
    place: Place,
    t: Translate,
    categoryColor: (String) -> String,
    use24Hour: Boolean? = null,
    now: Instant = Instant.now(),
): PlaceDisplay {
    val title = getSearchResultName(place)
    val address = formatAddress(place)
    val rawType = place.placeType?.value
    val hasRealName = !place.name?.value.isNullOrEmpty()
    val status = resolveOpeningStatus(place.openingHours?.value, place.timezone, now)
    return PlaceDisplay(
        id = place.id,
        title = title,
        icon = getSearchResultIconName(place),
        iconPack = getSearchResultIconPack(place),
        customColor = categoryColor(getSearchResultCategory(place)),
        imageUrl = null,
        placeType = rawType?.takeIf { hasRealName && it.isNotEmpty() && it !in UNINFORMATIVE_PLACE_TYPES }?.let { capitalize(it) },
        address = address.takeIf { it.isNotEmpty() && it != title },
        summary = place.summary,
        phone = place.contactInfo.phone?.value,
        rating = place.ratings?.rating?.value?.takeIf { it != 0.0 }?.let { it * 5 },
        reviewCount = place.ratings?.reviewCount?.value,
        openState = status?.let { if (it.isOpen) OpenState.Open else OpenState.Closed },
        hoursText = status?.let { openingStatusLine(describeOpeningStatus(it, t, use24Hour = use24Hour)) },
    )
}
