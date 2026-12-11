package app.parchment.lib.place.booking

import app.parchment.lib.web.WebLink

/** `lib/place/booking-brands.ts`: a booking or delivery site's mark, a coloured tile holding a letter or a 20×20 path. */
data class BookingBrand(
    val key: String,
    val name: String,
    /** Absent for a brand whose host also serves unrelated pages. */
    val host: Regex?,
    val background: Long,
    val foreground: Long,
    val letter: String? = null,
    /** Drawn in [foreground] on a 20×20 grid, in place of the letter. */
    val path: String? = null,
    /** Second colour for a dot in the mark. */
    val accent: Long? = null,
) {
    companion object {
        private fun host(pattern: String) = Regex(pattern)

        val all = listOf(
            BookingBrand(
                "opentable", "OpenTable", host("(^|\\.)opentable\\.[a-z.]+$"), 0xFFDA3743, 0xFFFFFFFF,
                path = "M8 5.6a4.4 4.4 0 1 1 0 8.8 4.4 4.4 0 0 1 0-8.8Zm0 2.2a2.2 2.2 0 1 0 0 4.4 2.2 2.2 0 0 0 0-4.4ZM14.6 8.6a1.4 1.4 0 1 1 0 2.8 1.4 1.4 0 0 1 0-2.8Z",
            ),
            BookingBrand("resy", "Resy", host("(^|\\.)resy\\.com$"), 0xFFFF462D, 0xFFFFFFFF, letter = "R"),
            BookingBrand("tock", "Tock", host("(^|\\.)exploretock\\.com$"), 0xFF1C1C1C, 0xFFFFFFFF, letter = "T"),
            BookingBrand("sevenrooms", "SevenRooms", host("(^|\\.)sevenrooms\\.com$"), 0xFF0B1F3A, 0xFFFFFFFF, letter = "7"),
            BookingBrand("yelp", "Yelp", host("(^|\\.)yelp\\.[a-z.]+$"), 0xFFD32323, 0xFFFFFFFF, letter = "y"),
            BookingBrand("bookingcom", "Booking.com", host("(^|\\.)booking\\.com$"), 0xFF003580, 0xFFFFFFFF, letter = "B", accent = 0xFF00A2FF),
            BookingBrand("expedia", "Expedia", host("(^|\\.)expedia\\.[a-z.]+$"), 0xFFFDDB32, 0xFF191E3B, path = "M6 5.5h8.5V14h-2.4V9.6l-5.4 5.4L5 13.3l5.4-5.4H6Z"),
            BookingBrand("hotelscom", "Hotels.com", host("(^|\\.)hotels\\.com$"), 0xFFD32F2F, 0xFFFFFFFF, letter = "H"),
            BookingBrand("googleHotels", "Google Hotels", null, 0xFFFFFFFF, 0xFF4285F4, letter = "G"),
            BookingBrand("ubereats", "Uber Eats", host("(^|\\.)ubereats\\.com$"), 0xFF06C167, 0xFF142328, letter = "E"),
            BookingBrand("doordash", "DoorDash", host("(^|\\.)doordash\\.com$"), 0xFFFF3008, 0xFFFFFFFF, path = "M3.5 6.5h8.2a4.2 4.2 0 0 1 0 8.4H7.4l1.4-2.2h2.9a2 2 0 0 0 0-4H4.9Z"),
            BookingBrand("grubhub", "Grubhub", host("(^|\\.)grubhub\\.com$"), 0xFFFF8000, 0xFFFFFFFF, letter = "g"),
            BookingBrand("seamless", "Seamless", host("(^|\\.)seamless\\.com$"), 0xFF1D80D9, 0xFFFFFFFF, letter = "S"),
            BookingBrand("postmates", "Postmates", host("(^|\\.)postmates\\.com$"), 0xFF1C1C1C, 0xFFFFFFFF, letter = "P"),
            BookingBrand("deliveroo", "Deliveroo", host("(^|\\.)deliveroo\\.[a-z.]+$"), 0xFF00CCBC, 0xFFFFFFFF, letter = "D"),
            BookingBrand("justeat", "Just Eat", host("(^|\\.)just-eat\\.[a-z.]+$"), 0xFFFF8000, 0xFFFFFFFF, letter = "J"),
        )

        fun named(key: String?): BookingBrand? = all.firstOrNull { it.key == key }

        /** The brand whose site a URL is on. */
        fun of(url: String): BookingBrand? {
            val host = WebLink.host(url) ?: return null
            return all.firstOrNull { it.host?.containsMatchIn(host) == true }
        }
    }
}
