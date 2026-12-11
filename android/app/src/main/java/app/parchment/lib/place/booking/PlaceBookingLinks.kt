package app.parchment.lib.place.booking

import app.parchment.lib.web.WebLink
import app.parchment.types.Coordinates
import app.parchment.types.PlaceAction
import app.parchment.types.PlaceActionKind
import app.parchment.types.VenueProvider
import java.text.Normalizer
import java.util.Locale

/** `lib/place/place-booking.ts`: the ways to book a place, best first, and where to order delivery from it. */
object PlaceBookingLinks {
    sealed interface Provider {
        /** The `place.booking.providers.*` key. */
        val key: String

        data class Venue(val provider: VenueProvider) : Provider {
            override val key get() = provider.key
        }

        /** The place's own booking page on a site we have no name for. */
        data object OwnSite : Provider {
            override val key = "venue"
        }

        /** A page from the place's data on some other site, named after it. */
        data object Other : Provider {
            override val key = "other"
        }

        data object GoogleHotels : Provider {
            override val key = "googleHotels"
        }

        data object Search : Provider {
            override val key = "search"
        }
    }

    data class Link(
        val provider: Provider,
        val url: String,
        /** The site's name, for a provider we have no name for. */
        val name: String? = null,
        /** A search on the site rather than the place's own page there. */
        val search: Boolean = false,
    )

    data class DeliveryLink(val name: String, val url: String, val brand: String? = null)

    data class Target(
        val name: String,
        val tags: Map<String, String>,
        val center: Coordinates? = null,
        val locality: String? = null,
        val region: String? = null,
        val countryCode: String? = null,
        /** Prefills party size and dates on providers that take them. */
        val plan: VenuePlan? = null,
        /** The place's own pages on booking sites, from the match store. */
        val venues: Map<VenueProvider, String> = emptyMap(),
        /** Booking sites a person said don't list the place. */
        val unlisted: List<VenueProvider> = emptyList(),
        val actions: List<PlaceAction> = emptyList(),
        /** Overrides the kind read from tags, for a place known to be bookable some other way. */
        val kind: BookingKind? = null,
    )

    private val US_STATES = ("AL AK AZ AR CA CO CT DE DC FL GA HI ID IL IN IA KS KY LA ME MD MA MI MN MS MO MT NE NV NH NJ NM " +
        "NY NC ND OH OK OR PA RI SC SD TN TX UT VT VA WA WV WI WY").split(" ").toSet()

    fun slugify(text: String): String = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("[\\u0300-\\u036f]"), "")
        .lowercase()
        .replace(Regex("[^a-z0-9]+"), "-")
        .replace(Regex("^-+|-+$"), "")

    private fun fixed5(value: Double) = String.format(Locale.ROOT, "%.5f", value)

    fun openTableSearchUrl(target: Target): String {
        val query = mutableListOf("term" to target.name)
        target.center?.let { query += listOf("latitude" to fixed5(it.lat), "longitude" to fixed5(it.lng)) }
        target.plan?.let { query += listOf("covers" to it.party.toString(), "dateTime" to it.tableTime) }
        return WebLink.build("https://www.opentable.com/s", query)
    }

    private fun isInUs(target: Target): Boolean {
        val country = target.countryCode ?: target.tags["addr:country"]
        if (country != null) return country.trim().uppercase() == "US"
        return (target.center?.lng ?: 0.0) < -50
    }

    /** Resy addresses its markets as `<city>-<state>`, so a search needs a US city and state code. */
    fun resySearchUrl(target: Target): String? {
        val state = (target.region ?: target.tags["addr:state"])?.trim()?.uppercase().orEmpty()
        val city = slugify(target.locality ?: target.tags["addr:city"].orEmpty())
        if (state !in US_STATES || city.isEmpty() || !isInUs(target)) return null
        val query = mutableListOf("query" to target.name)
        target.plan?.let { query += listOf("date" to it.day, "seats" to it.party.toString()) }
        return WebLink.build("https://resy.com/cities/$city-${state.lowercase()}/search", query)
    }

    private fun stayQuery(target: Target) = listOfNotNull(target.name, target.locality).filter { it.isNotEmpty() }.joinToString(", ")

    fun bookingComSearchUrl(target: Target): String {
        val query = mutableListOf("ss" to stayQuery(target))
        target.plan?.let { query += listOf("checkin" to it.day, "checkout" to it.checkout, "group_adults" to it.party.toString(), "no_rooms" to "1") }
        return WebLink.build("https://www.booking.com/searchresults.html", query)
    }

    fun expediaSearchUrl(target: Target): String {
        val query = mutableListOf("destination" to stayQuery(target))
        target.plan?.let { query += listOf("startDate" to it.day, "endDate" to it.checkout, "adults" to it.party.toString()) }
        return WebLink.build("https://www.expedia.com/Hotel-Search", query)
    }

    fun googleHotelsSearchUrl(target: Target): String = WebLink.build("https://www.google.com/travel/search", listOf("q" to stayQuery(target)))

    fun webSearchUrl(target: Target): String {
        val terms = listOfNotNull(target.name, target.locality, "reservations").filter { it.isNotEmpty() }.joinToString(" ")
        return WebLink.build("https://www.google.com/search", listOf("q" to terms))
    }

    private fun searches(kind: BookingKind): List<Pair<Provider, (Target) -> String?>> = when (kind) {
        BookingKind.Table -> listOf(
            Provider.Venue(VenueProvider.OpenTable) to ::openTableSearchUrl,
            Provider.Venue(VenueProvider.Resy) to ::resySearchUrl,
            Provider.Search to ::webSearchUrl,
        )
        BookingKind.Stay -> listOf(
            Provider.Venue(VenueProvider.BookingCom) to ::bookingComSearchUrl,
            Provider.Venue(VenueProvider.Expedia) to ::expediaSearchUrl,
            Provider.GoogleHotels to ::googleHotelsSearchUrl,
        )
        BookingKind.Ahead -> listOf(Provider.Search to ::webSearchUrl)
    }

    /**
     * On a known site it's that site's venue page, prefilled. On any other site, the place's own tagged page is
     * "their website", and a link from elsewhere is named after its site.
     */
    private fun directLink(raw: String, target: Target, own: Boolean): Link {
        VenuePages.providerOf(raw)?.let { provider ->
            val url = VenuePages.parse(provider, raw)?.let { VenuePages.pageUrl(provider, it, target.plan) }
            return Link(Provider.Venue(provider), url ?: raw)
        }
        if (own) return Link(Provider.OwnSite, raw)
        return Link(Provider.Other, raw, name = BookingBrand.of(raw)?.name ?: WebLink.siteName(raw))
    }

    /**
     * Its own pages on booking sites when any is known; otherwise searches, so a search never sits beside a real page
     * and passes for one. Empty when it can't be booked.
     */
    fun links(target: Target): List<Link> {
        val kind = target.kind ?: BookingKind.of(target.tags) ?: return emptyList()
        if (target.name.isBlank()) return emptyList()

        val links = mutableListOf<Link>()
        fun add(link: Link?) {
            if (link != null && links.none { it.provider == link.provider && it.name == link.name }) links += link
        }

        for (provider in VenuePages.providers(kind)) {
            add(target.venues[provider]?.let { VenuePages.pageUrl(provider, it, target.plan) }?.let { Link(Provider.Venue(provider), it) })
        }
        BookingKind.venueBookingUrl(target.tags)?.let { add(directLink(it, target, own = true)) }
        target.actions.filter { it.kind == PlaceActionKind.Reservation }.forEach { add(directLink(it.url, target, own = false)) }

        if (links.isNotEmpty()) return links

        for ((provider, search) in searches(kind)) {
            if (provider is Provider.Venue && provider.provider in target.unlisted) continue
            add(search(target)?.let { Link(provider, it, search = true) })
        }
        return links
    }

    /** One link per delivery service. */
    fun deliveryLinks(actions: List<PlaceAction>): List<DeliveryLink> {
        val links = mutableListOf<DeliveryLink>()
        for (action in actions.filter { it.kind == PlaceActionKind.Delivery }) {
            val host = WebLink.host(action.url) ?: continue
            val brand = BookingBrand.of(action.url)
            val name = brand?.name ?: host.removePrefix("www.")
            if (links.none { it.name == name }) links += DeliveryLink(name, action.url, brand?.key)
        }
        return links
    }
}
