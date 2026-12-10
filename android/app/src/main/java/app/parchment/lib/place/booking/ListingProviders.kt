package app.parchment.lib.place.booking

import app.parchment.lib.text.capitalize
import app.parchment.lib.text.formatWord

/** `lib/place/listing-providers.ts`: names and ids for the business listings a place is matched to. */
object ListingProviders {
    private val NAMES = mapOf(
        "google" to "Google", "foursquare" to "Foursquare", "opentable" to "OpenTable", "resy" to "Resy", "yelp" to "Yelp",
        "tripadvisor" to "Tripadvisor", "tock" to "Tock", "sevenrooms" to "SevenRooms", "bookingcom" to "Booking.com",
        "expedia" to "Expedia", "hotelscom" to "Hotels.com", "liteapi" to "LiteAPI", "google_hotels" to "Google Hotels",
    )
    private val OSM_ID = Regex("^(node|way|relation)/[1-9]\\d*$")
    private val SLUG = Regex("^[a-z][a-z0-9]*(-[a-z0-9]+)*$")

    /** Brand name for a listing provider key; unknown providers read as their capitalised key. */
    fun name(provider: String): String = NAMES[provider] ?: capitalize(provider)

    /** The OSM id the listing store keys a place by, or null when it can't hold listings for it. */
    fun placeId(externalIds: Map<String, String>): String? = externalIds["osm"]?.takeIf { OSM_ID.matches(it) }

    /** A listing's name, or its id read as words when the id is a page slug; null for opaque ids. */
    fun title(id: String, name: String?): String? {
        if (!name.isNullOrEmpty()) return name
        val slug = id.substringAfterLast('/')
        val isSlug = SLUG.matches(slug) && ('-' in slug || '/' in id)
        return if (isSlug) formatWord(slug) else null
    }
}
