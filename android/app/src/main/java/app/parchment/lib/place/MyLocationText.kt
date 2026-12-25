package app.parchment.lib.place

import app.parchment.lib.guidance.SpokenDistance
import app.parchment.lib.guidance.bannerDistance
import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import java.time.Instant
import java.util.Locale

// What `MyLocation.vue` says about where the user is.

/** The place the user is inside, else their address, else the coordinates to 5 decimals; null without a fix. */
fun myLocationLabel(place: Place?, position: Coordinates?): String? {
    position ?: return null
    return place?.takeUnless { it.id.startsWith("coords/") }?.name?.value?.takeIf { it.isNotEmpty() }
        ?: place?.let(::formatAddress)?.takeIf { it.isNotEmpty() }
        ?: String.format(Locale.ROOT, "%.5f, %.5f", position.lat, position.lng)
}

/** The accuracy as guidance's banner rounds a distance, e.g. 10 m or 30 ft. */
fun myLocationAccuracy(meters: Double?, metric: Boolean): SpokenDistance? =
    meters?.takeIf { it >= 0 }?.let { bannerDistance(it, metric) }

/** Before the place answers, the page is built on the bare point, as the web's partial place. */
fun pointPlace(position: Coordinates): Place =
    Place(id = "", geometry = AttributedValue(PlaceGeometry(type = "point", center = position), "local", Instant.now().toString()))
