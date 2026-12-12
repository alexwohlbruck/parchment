package app.parchment.wear.lib.place

import app.parchment.lib.i18n.Translate
import app.parchment.lib.place.OpeningState
import app.parchment.lib.place.describeOpeningStatus
import app.parchment.lib.place.formatClockTime
import app.parchment.lib.place.getLocalDayAndTime
import app.parchment.lib.place.openingStatusLine
import app.parchment.lib.place.resolveOpeningStatus
import app.parchment.lib.watch.WatchPlace
import app.parchment.types.OpeningHours
import app.parchment.types.Place
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

/** One day of a place's week: its name and its hours, or *Closed*. */
data class HoursDay(val day: String, val hours: String, val today: Boolean)

/** What a watch place page shows (31o), each line null when the place doesn't say. */
data class PlacePage(
    val name: String,
    val type: String? = null,
    /** *Open now · Closes 9 PM*, *Opens at 7 AM*, *Closed*. */
    val status: String? = null,
    val open: Boolean? = null,
    val today: String? = null,
    /** From today on; empty when there's no weekly schedule. */
    val week: List<HoursDay> = emptyList(),
    val address: String? = null,
    val phone: String? = null,
    /** *4.5 ★ · 120 ratings*. */
    val rating: String? = null,
)

/** Types that say nothing a name doesn't. */
private val UNINFORMATIVE_TYPES = setOf("place", "poi", "Point", "LineString", "Polygon", "MultiPolygon", "Line", "Area")

/** The sources `GET /places/details` looks a place up in by id; anything else goes by name and point. */
private val DETAIL_SOURCES = setOf("osm", "pelias", "google", "foursquare", "geoapify", "overture", "web")

/** `GET /places/details` parameters for [place]: its own id when it has one, else its name and point. */
fun detailsQuery(place: WatchPlace): Map<String, String> {
    val key = place.path?.removePrefix("/place/") ?: place.id
    val source = key.substringBefore('/', "")
    val id = key.substringAfter('/', "")
    val lookup = when {
        source in DETAIL_SOURCES && id.isNotEmpty() -> mapOf("source" to source, "id" to id)
        place.kind == null && source != "coords" -> mapOf("name" to place.name, "lat" to place.lat.toString(), "lng" to place.lng.toString())
        else -> mapOf("lat" to place.lat.toString(), "lng" to place.lng.toString())
    }
    return lookup + ("fields" to "watch")
}

/** [place] as its page reads, or only [saved]'s name while the details haven't come (or can't, offline). */
fun placePage(
    saved: WatchPlace,
    place: Place?,
    t: Translate,
    now: Instant = Instant.now(),
    deviceZone: ZoneId = ZoneId.systemDefault(),
    locale: Locale = Locale.getDefault(),
): PlacePage {
    if (place == null) return PlacePage(saved.name)
    val hours = place.openingHours?.value
    val status = resolveOpeningStatus(hours, place.timezone, now, deviceZone)
    val week = weekHours(hours, place.timezone, t, now, deviceZone, locale)
    val hasName = !place.name?.value.isNullOrEmpty()
    return PlacePage(
        name = place.name?.value?.ifEmpty { null } ?: saved.name,
        type = place.placeType?.value?.takeIf { hasName && it.isNotEmpty() && it !in UNINFORMATIVE_TYPES }?.replaceFirstChar { it.titlecase(locale) },
        status = status?.let { openingStatusLine(describeOpeningStatus(it, t, locale)) },
        open = status?.isOpen,
        today = week.firstOrNull()?.hours?.takeIf { status?.state != OpeningState.Open24x7 },
        week = week,
        address = addressLine(place),
        phone = place.contactInfo.phone?.value?.ifEmpty { null },
        rating = ratingLine(place, t, locale),
    )
}

/** Each day from today, its spans joined: *7 AM – 3 PM, 5 – 9 PM*. */
private fun weekHours(hours: OpeningHours?, timezone: String?, t: Translate, now: Instant, deviceZone: ZoneId, locale: Locale): List<HoursDay> {
    if (hours == null || hours.isOpen24x7 || hours.isPermanentlyClosed || hours.regularHours.isEmpty()) return emptyList()
    val today = getLocalDayAndTime(timezone, now, deviceZone).day
    fun clock(time: String) = formatClockTime(time, omitZeroMinutes = true, locale = locale)
    return (0 until 7).map { offset ->
        val day = (today + offset) % 7
        val spans = hours.regularHours.filter { it.day == day }.sortedBy { it.open }
        HoursDay(
            day = t("place.hours.days.$day"),
            hours = spans.joinToString(", ") { "${clock(it.open)} – ${clock(it.close)}" }.ifEmpty { t("place.hours.closed") },
            today = offset == 0,
        )
    }
}

private fun addressLine(place: Place): String? {
    val address = place.address?.value ?: return null
    val formatted = address.formatted
    val street = listOfNotNull(address.street1, address.street2).filter { it.isNotEmpty() }.joinToString(" ")
    return listOf(street, address.locality.orEmpty()).filter { it.isNotEmpty() }.joinToString(", ").takeIf { it.isNotEmpty() } ?: formatted
}

/** Ratings are stored 0–1 and shown out of 5, as the phone shows them. */
private fun ratingLine(place: Place, t: Translate, locale: Locale): String? {
    val ratings = place.ratings ?: return null
    val rating = ratings.rating.value.takeIf { it > 0 } ?: return null
    val stars = String.format(locale, "%.1f ★", rating * 5)
    val count = ratings.reviewCount.value.toInt().takeIf { it > 0 } ?: return stars
    return "$stars · ${t.plural("place.reviews.ratings", count, mapOf("count" to count.toString()))}"
}
