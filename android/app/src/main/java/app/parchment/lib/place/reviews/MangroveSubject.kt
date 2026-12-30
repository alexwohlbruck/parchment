package app.parchment.lib.place.reviews

import app.parchment.lib.identity.JsJson
import app.parchment.lib.web.WebLink
import java.net.URLDecoder

/** `server/src/lib/place/mangrove.ts` and the `mangrove-reviews` package's `escapeGeoSub`: how Mangrove names a place. */
object MangroveSubject {
    /** Metres around the place's centre that a review's location may fall within. */
    private const val UNCERTAINTY = 50
    private const val MARESI = "urn:maresi:"

    /** The `geo:` URI Mangrove files place reviews under, matched by proximity and a loose name comparison. */
    fun subject(name: String, lat: Double, lng: Double): String =
        "geo:${JsJson.formatNumber(lat)},${JsJson.formatNumber(lng)}?q=${WebLink.encodeURIComponent(name)}&u=$UNCERTAINTY"

    /** The signature an edit or delete targets: an edit's subject points at the original review. */
    fun originalSignature(signature: String, sub: String, action: String?): String =
        if (action == "edit" && sub.startsWith(MARESI)) sub.removePrefix(MARESI) else signature

    /** A `geo:` subject with its `q` re-escaped as the Mangrove Review Standard asks, for querying reviews. */
    fun escapeGeo(sub: String): String {
        val queryStart = sub.indexOf('?')
        if (!sub.startsWith("geo:") || queryStart < 0) return sub
        val q = mutableListOf<String>()
        val rest = mutableListOf<Pair<String, String>>()
        var hasQ = false
        for (pair in sub.substring(queryStart + 1).split('&').filter { it.isNotEmpty() }) {
            val parts = pair.split('=', limit = 2)
            val key = formDecode(parts[0])
            val value = if (parts.size > 1) formDecode(parts[1]) else ""
            when {
                key == "q" -> {
                    hasQ = true
                    q += value.trim()
                }
                key.isNotBlank() && value.isEmpty() -> q += listOf("&", key.trim())
                else -> rest += key to value
            }
        }
        if (!hasQ && q.isEmpty()) return sub
        return sub.substring(0, queryStart) + "?q=" + WebLink.encodeURIComponent(q.joinToString(" ")) + rest.joinToString("") { "&${it.first}=${it.second}" }
    }

    private fun formDecode(text: String) = runCatching { URLDecoder.decode(text, Charsets.UTF_8.name()) }.getOrDefault(text)
}
