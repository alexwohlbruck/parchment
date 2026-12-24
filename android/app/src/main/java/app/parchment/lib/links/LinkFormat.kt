package app.parchment.lib.links

import java.net.URLDecoder

/**
 * Parchment's link format, modelled on Google's Maps URLs, as the web's `lib/links/link-format.ts` reads it. All three
 * clients pass the table in `web/src/test/fixtures/links/links.json`.
 */
object LinkFormat {
    const val SCHEME = "parchment"

    /** The directions stop that stands for the person's location. */
    const val HERE_WAYPOINT = "here"

    private val TRAVEL_MODES = mapOf(
        "driving" to "driving",
        "walking" to "walking",
        "bicycling" to "cycling",
        "cycling" to "cycling",
        "transit" to "transit",
    )

    private const val NUMBER = """-?\d+(?:\.\d+)?"""
    private val POINT = Regex("""^\s*($NUMBER)\s*,\s*($NUMBER)\s*(?:,([\s\S]*))?$""")
    private val MAP_VIEW = Regex("""^/@($NUMBER),($NUMBER)(?:[,/].*)?$""")
    private val SCHEME_PREFIX = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*):""")
    private val DIR = Regex("""^/dir/?$""", RegexOption.IGNORE_CASE)
    private val SEARCH = Regex("""^/search/?$""", RegexOption.IGNORE_CASE)
    private val PLACE = Regex("""^/place/?$""", RegexOption.IGNORE_CASE)
    private const val UNRESERVED = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~,"

    private data class Point(val lat: String, val lng: String, val label: String?)

    private data class Parts(val path: String, val query: String, val fragment: String)

    /** The web path any Parchment link opens: the documented format rewritten, every other path as it is. */
    fun path(link: String): String {
        formatPath(link)?.let { return it }
        val (path, query, fragment) = parts(link)
        return path + (if (query.isNotEmpty()) "?$query" else "") + (if (fragment.isNotEmpty()) "#$fragment" else "")
    }

    /** The web path a documented-format link opens; null for any other path. */
    fun formatPath(link: String): String? {
        val (path, query) = parts(link)
        MAP_VIEW.matchEntire(path)?.let { m ->
            return point("${m.groupValues[1]},${m.groupValues[2]}")?.let { placePath(it, null) }
        }
        val params = params(query)
        if (DIR.matches(path)) return directions(params)
        if (params["api"] != "1") return null
        if (SEARCH.matches(path)) return search(params["query"].orEmpty())
        if (PLACE.matches(path)) return place(params)
        return null
    }

    /** Percent-encodes all but A-Z a-z 0-9 - . _ ~ and the comma, the same on every client. */
    fun encode(value: String): String = buildString {
        for (byte in value.toByteArray(Charsets.UTF_8)) {
            val c = (byte.toInt() and 0xFF).toChar()
            if (c in UNRESERVED) append(c) else append('%').append("%02X".format(byte.toInt() and 0xFF))
        }
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, Charsets.UTF_8.name()) }.getOrElse { value.replace('+', ' ') }

    private fun params(query: String): Map<String, String> {
        val map = linkedMapOf<String, String>()
        for (pair in query.split('&')) {
            if (pair.isEmpty()) continue
            val at = pair.indexOf('=')
            val name = decode(if (at < 0) pair else pair.substring(0, at))
            if (name !in map) map[name] = if (at < 0) "" else decode(pair.substring(at + 1))
        }
        return map
    }

    private fun parts(link: String): Parts {
        var rest = link.trim()
        SCHEME_PREFIX.find(rest)?.let { scheme ->
            rest = rest.substring(scheme.value.length)
            if (rest.startsWith("//")) {
                rest = rest.substring(2)
                val end = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
                val authority = if (end < 0) rest else rest.substring(0, end)
                rest = if (end < 0) "" else rest.substring(end)
                // `parchment://dir/…` names the section as its host.
                if (scheme.groupValues[1].equals(SCHEME, ignoreCase = true) && authority.isNotEmpty()) rest = "/$authority$rest"
            }
        }
        val hash = rest.indexOf('#')
        val fragment = if (hash < 0) "" else rest.substring(hash + 1)
        val beforeHash = if (hash < 0) rest else rest.substring(0, hash)
        val mark = beforeHash.indexOf('?')
        val path = if (mark < 0) beforeHash else beforeHash.substring(0, mark)
        return Parts(path.ifEmpty { "/" }, if (mark < 0) "" else beforeHash.substring(mark + 1), fragment)
    }

    private fun point(text: String?): Point? {
        val m = text?.let { POINT.matchEntire(it) } ?: return null
        val (lat, lng) = m.groupValues[1] to m.groupValues[2]
        if (kotlin.math.abs(lat.toDouble()) > 90 || kotlin.math.abs(lng.toDouble()) > 180) return null
        return Point(lat, lng, m.groupValues[3].trim().ifEmpty { null })
    }

    private fun wp(p: Point) = "${p.lat},${p.lng}" + (p.label?.let { ",${encode(it)}" } ?: "")

    private fun search(text: String) = text.trim().let { if (it.isEmpty()) "/search" else "/search?q=${encode(it)}" }

    private fun directions(query: Map<String, String>): String {
        val destination = query["destination"]?.trim().orEmpty()
        if (destination.isEmpty()) return "/directions"
        val to = point(destination) ?: return search(destination)
        val from = point(query["origin"])
        val via = query["waypoints"].orEmpty().split('|').mapNotNull(::point)
        val stops = listOf(from?.let(::wp) ?: HERE_WAYPOINT) + via.map(::wp) + wp(to)
        val mode = TRAVEL_MODES[query["travelmode"].orEmpty().trim().lowercase()]
        return "/directions?" + stops.joinToString("&") { "wp=$it" } + (mode?.let { "&mode=$it" } ?: "")
    }

    private fun placePath(p: Point, name: String?) =
        if (name != null) "/place/location/${encode(name)}/${p.lat}/${p.lng}" else "/place/coords/${p.lat}/${p.lng}"

    private fun place(query: Map<String, String>): String {
        val text = query["query"]?.trim().orEmpty()
        val asPoint = point(text)
        point(query["ll"])?.let { return placePath(it, if (asPoint == null) text.ifEmpty { null } else null) }
        if (asPoint != null) return placePath(asPoint, asPoint.label)
        return if (text.isNotEmpty()) search(text) else "/"
    }
}
