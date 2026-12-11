package app.parchment.lib.place.booking

import app.parchment.lib.web.WebLink

/** `server/src/lib/place/booking/booking-kind.ts`: what booking a place means, read from its tags. */
enum class BookingKind(val key: String) {
    Table("table"), Stay("stay"), Ahead("ahead");

    enum class Policy(val key: String) { Yes("yes"), Recommended("recommended"), Required("required") }

    companion object {
        private val VENUE_URL_KEYS = listOf("reservation:website", "website:reservation", "website:reservations", "website:booking")
        private val DINING_AMENITIES = setOf("restaurant", "cafe", "bar", "pub", "biergarten", "food_court")
        private val LODGING_TOURISM = setOf("hotel", "motel", "hostel", "guest_house", "apartment", "chalet")

        private fun reservationValue(tags: Map<String, String>) = (tags["reservation"] ?: tags["reservations"])?.trim()?.lowercase()

        fun policy(tags: Map<String, String>?): Policy? = tags?.let(::reservationValue)?.let { value -> Policy.entries.firstOrNull { it.key == value } }

        fun isDining(tags: Map<String, String>) = tags["amenity"] in DINING_AMENITIES || tags["cuisine"] != null

        fun isLodging(tags: Map<String, String>) = tags["tourism"] in LODGING_TOURISM

        private fun refusesReservations(tags: Map<String, String>) = reservationValue(tags) == "no"

        /** Null when the place can't be booked. Lodging is bookable unless tagged otherwise. */
        fun of(tags: Map<String, String>?): BookingKind? {
            tags ?: return null
            if (isLodging(tags)) return if (refusesReservations(tags)) null else Stay
            policy(tags) ?: return null
            return if (isDining(tags)) Table else Ahead
        }

        /** From the tags, or for dining or lodging whose tags don't say, from a booking page known for it elsewhere. */
        fun effective(tags: Map<String, String>, knownElsewhere: Boolean): BookingKind? {
            val kind = of(tags)
            if (kind != null || !knownElsewhere || tags["reservation"] == "no") return kind
            if (isLodging(tags)) return Stay
            return if (isDining(tags)) Table else null
        }

        /** The place's own booking page from its tags, when it has a usable http(s) one. */
        fun venueBookingUrl(tags: Map<String, String>): String? =
            VENUE_URL_KEYS.firstNotNullOfOrNull { key -> tags[key]?.trim()?.takeIf { it.isNotEmpty() && WebLink.host(it) != null } }
    }
}
