package app.parchment.lib.libraryimport

import java.net.URI
import java.net.URLDecoder

// The web's lib/library/import/google-maps-url.ts.

/** What a Google Maps link says about a place: its customer id, or a spot when it's a dropped pin. */
data class GoogleMapsLink(val cid: String? = null, val lat: Double? = null, val lng: Double? = null)

private val FEATURE_ID = Regex("!1s0x[0-9a-f]+:0x([0-9a-f]+)", RegexOption.IGNORE_CASE)
private val COORDINATE_PAIR = Regex("""^(-?\d{1,2}(?:\.\d+)?),\s*(-?\d{1,3}(?:\.\d+)?)$""")
private val SEARCH_PATH = Regex("/maps/search/([^/]+)")

private fun coordinates(text: String?): GoogleMapsLink {
    val match = text?.trim()?.let(COORDINATE_PAIR::matchEntire) ?: return GoogleMapsLink()
    val lat = match.groupValues[1].toDouble()
    val lng = match.groupValues[2].toDouble()
    // Takeout links a starred place it has no position for to 0,0.
    if (lat == 0.0 && lng == 0.0) return GoogleMapsLink()
    return if (kotlin.math.abs(lat) <= 90 && kotlin.math.abs(lng) <= 180) GoogleMapsLink(lat = lat, lng = lng) else GoogleMapsLink()
}

private fun decode(text: String) = runCatching { URLDecoder.decode(text.replace("+", "%2B"), "UTF-8") }.getOrDefault(text)

/**
 * Reads the links Google puts in Takeout: `/maps/place/<name>/data=…!1s0x…:0x…` whose second half is the cid in hex,
 * `?cid=…`, and `/maps/search/<lat>,<lng>` for dropped pins.
 */
fun readGoogleMapsUrl(url: String): GoogleMapsLink {
    val uri = runCatching { URI(url.replace(" ", "%20").replace("'", "%27")) }.getOrNull()?.takeIf { it.scheme != null && it.host != null }
        ?: return GoogleMapsLink()
    val query = uri.rawQuery.orEmpty().split("&").mapNotNull { part ->
        val (key, value) = part.split("=", limit = 2).takeIf { it.size == 2 } ?: return@mapNotNull null
        decode(key) to URLDecoder.decode(value, "UTF-8")
    }.toMap()
    query["cid"]?.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.let { return GoogleMapsLink(cid = it) }

    val path = decode(uri.rawPath.orEmpty())
    FEATURE_ID.find(path)?.let { match ->
        match.groupValues[1].toULongOrNull(16)?.let { return GoogleMapsLink(cid = it.toString()) }
    }
    return coordinates(SEARCH_PATH.find(path)?.groupValues?.get(1) ?: query["q"] ?: query["query"])
}
