package app.parchment.lib.place

import app.parchment.lib.i18n.Translate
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
    val placeType = rawType?.takeIf { hasRealName && it.isNotEmpty() && it !in UNINFORMATIVE_PLACE_TYPES }?.let { capitalize(it) }
    return PlaceDisplay(
        id = place.id,
        title = title,
        icon = getSearchResultIconName(place),
        iconPack = getSearchResultIconPack(place),
        customColor = categoryColor(getSearchResultCategory(place)),
        imageUrl = null,
        placeType = placeType,
        address = address.takeIf { it.isNotEmpty() && it != title },
        summary = rowSummary(place, placeType),
        phone = place.contactInfo.phone?.value,
        rating = place.ratings?.rating?.value?.takeIf { it != 0.0 }?.let { it * 5 },
        reviewCount = place.ratings?.reviewCount?.value,
        openState = status?.let { if (it.isOpen) OpenState.Open else OpenState.Closed },
        hoursText = status?.let { openingStatusLine(describeOpeningStatus(it, t, use24Hour = use24Hour)) },
    )
}

/**
 * The server's summary without the parts that name the category again: its type, or the cuisine it leads with for food
 * places ("Coffee Shop" under "Coffeehouse"). The type line is the row's one category, as in the header.
 */
fun rowSummary(place: Place, type: String?): String? {
    val cuisine = place.tags?.get("cuisine")?.split(';')?.firstOrNull()?.trim()?.replace(Regex("[-_]"), " ")
        ?.split(' ')?.joinToString(" ") { word -> word.replaceFirstChar { it.uppercaseChar() } }
    val repeats = listOfNotNull(type, cuisine).map { it.lowercase() }.toSet()
    val parts = place.summary.orEmpty().split(" · ").filter { it.isNotEmpty() && it.lowercase() !in repeats }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}
