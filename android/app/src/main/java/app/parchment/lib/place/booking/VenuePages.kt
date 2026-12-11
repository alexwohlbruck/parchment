package app.parchment.lib.place.booking

import app.parchment.lib.web.WebLink
import app.parchment.types.VenueProvider
import app.parchment.types.VenueProvider.BookingCom
import app.parchment.types.VenueProvider.Expedia
import app.parchment.types.VenueProvider.HotelsCom
import app.parchment.types.VenueProvider.OpenTable
import app.parchment.types.VenueProvider.Resy
import app.parchment.types.VenueProvider.SevenRooms
import app.parchment.types.VenueProvider.Tock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Who is going and when, as booking sites read it. */
data class VenuePlan(
    val party: Int,
    /** YYYY-MM-DD */
    val day: String,
    /** YYYY-MM-DD, for stays. */
    val checkout: String,
    /** YYYY-MM-DDTHH:mm, for tables. */
    val tableTime: String,
)

/** `server/src/lib/place/booking/booking-venues.ts`: venue pages on booking sites, read from and written as links. */
object VenuePages {
    private const val SLUG = "[a-z0-9][a-z0-9-]*"

    fun providers(kind: BookingKind): List<VenueProvider> = when (kind) {
        BookingKind.Table -> listOf(OpenTable, Resy, Tock, SevenRooms)
        BookingKind.Stay -> listOf(BookingCom, Expedia, HotelsCom)
        BookingKind.Ahead -> emptyList()
    }

    /** Ids are host-free paths, so a stored id can only ever build a link back to that provider. */
    private fun idPattern(provider: VenueProvider) = Regex(
        when (provider) {
            OpenTable -> "^(r/$SLUG|rid/[1-9]\\d*)$"
            Resy -> "^$SLUG/$SLUG$"
            Tock, SevenRooms -> "^$SLUG$"
            BookingCom -> "^[a-z]{2}/$SLUG$"
            Expedia, HotelsCom -> "^[1-9]\\d*$"
        },
    )

    private fun hostPattern(provider: VenueProvider) = Regex(
        when (provider) {
            OpenTable -> "(^|\\.)opentable\\.[a-z.]+$"
            Resy -> "(^|\\.)resy\\.com$"
            Tock -> "(^|\\.)exploretock\\.com$"
            SevenRooms -> "(^|\\.)sevenrooms\\.com$"
            BookingCom -> "(^|\\.)booking\\.com$"
            Expedia -> "(^|\\.)expedia\\.[a-z.]+$"
            HotelsCom -> "(^|\\.)hotels\\.com$"
        },
    )

    fun isVenueId(provider: VenueProvider, id: String) = idPattern(provider).containsMatchIn(id)

    private fun toUrl(raw: String): HttpUrl? {
        val trimmed = raw.trim()
        val full = if (Regex("^https?://", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)) trimmed else "https://$trimmed"
        return full.toHttpUrlOrNull()?.takeIf { it.host.isNotEmpty() }
    }

    /** Which booking site a URL is on. */
    fun providerOf(raw: String): VenueProvider? {
        val host = toUrl(raw)?.host?.lowercase() ?: return null
        return VenueProvider.entries.firstOrNull { hostPattern(it).containsMatchIn(host) }
    }

    private fun group(pattern: String, text: String, index: Int = 1) = Regex(pattern).find(text)?.groups?.get(index)?.value

    private fun idFrom(provider: VenueProvider, url: HttpUrl): String? {
        val path = ("/" + url.pathSegments.joinToString("/")).lowercase().replace(Regex("/+$"), "")
        return when (provider) {
            OpenTable -> (url.queryParameter("rid") ?: group("/restaurant/profile/(\\d+)", path))?.let { "rid/$it" }
                ?: group("^(?:/[a-z]{2}(?:-[a-z]{2})?)?/r/([^/]+)$", path)?.let { "r/$it" }
            Resy -> Regex("^/cities/([^/]+)/(?:venues/)?([^/]+)$").find(path)?.groupValues
                ?.takeIf { it[2] != "search" }?.let { "${it[1]}/${it[2]}" }
            Tock -> group("^/([^/]+)", path)
            SevenRooms -> group("^/(?:reservations|explore)/([^/]+)", path)
            BookingCom -> Regex("^/hotel/([a-z]{2})/([^/.]+)(?:\\.[a-z-]+)?\\.html$").find(path)?.groupValues?.let { "${it[1]}/${it[2]}" }
            Expedia -> group("(?:^|[/.])h(\\d+)\\.hotel-information$", path) ?: url.queryParameter("hotelId")
            HotelsCom -> group("^/ho(\\d+)(?:/|$)", path)
        }
    }

    /** The venue id in a page URL from that booking site, or null when it isn't a venue page there. */
    fun parse(provider: VenueProvider, raw: String): String? {
        val url = toUrl(raw) ?: return null
        if (providerOf(raw) != provider) return null
        return idFrom(provider, url)?.takeIf { isVenueId(provider, it) }
    }

    /** The venue's own page, with the party and dates filled in when given. */
    fun pageUrl(provider: VenueProvider, id: String, plan: VenuePlan? = null): String? {
        if (!isVenueId(provider, id)) return null
        val parts = id.split("/")
        return when (provider) {
            OpenTable -> {
                val base = if (parts[0] == "rid") "https://www.opentable.com/restref/client/?rid=${parts[1]}" else "https://www.opentable.com/r/${parts[1]}"
                WebLink.build(base, plan?.let { listOf("covers" to it.party.toString(), "dateTime" to it.tableTime) }.orEmpty())
            }
            Resy -> WebLink.build("https://resy.com/cities/${parts[0]}/venues/${parts[1]}", plan?.let { listOf("date" to it.day, "seats" to it.party.toString()) }.orEmpty())
            Tock -> if (plan == null) "https://www.exploretock.com/$id"
            else WebLink.build("https://www.exploretock.com/$id/search", listOf("date" to plan.day, "size" to plan.party.toString(), "time" to plan.tableTime.drop(11)))
            SevenRooms -> WebLink.build("https://www.sevenrooms.com/reservations/$id", plan?.let { listOf("date" to it.day, "party_size" to it.party.toString()) }.orEmpty())
            BookingCom -> WebLink.build(
                "https://www.booking.com/hotel/$id.html",
                plan?.let { listOf("checkin" to it.day, "checkout" to it.checkout, "group_adults" to it.party.toString(), "no_rooms" to "1") }.orEmpty(),
            )
            Expedia -> WebLink.build("https://www.expedia.com/h$id.Hotel-Information", plan?.let(::expediaQuery).orEmpty())
            HotelsCom -> WebLink.build("https://www.hotels.com/ho$id/", plan?.let(::expediaQuery).orEmpty())
        }
    }

    private fun expediaQuery(plan: VenuePlan) = listOf("chkin" to plan.day, "chkout" to plan.checkout, "rm1" to "a${plan.party}")
}
