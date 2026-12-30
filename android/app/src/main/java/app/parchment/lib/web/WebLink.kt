package app.parchment.lib.web

import java.net.URLEncoder
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Link building as the web's `URL` and `URLSearchParams` do it, so a ported link matches the web's to the byte. */
object WebLink {
    /** [base] with [query] appended in order, form-encoded (spaces as `+`, everything but `*-._` and alphanumerics escaped). */
    fun build(base: String, query: List<Pair<String, String>>): String {
        if (query.isEmpty()) return base
        val joined = query.joinToString("&") { (key, value) -> "${formEncode(key)}=${formEncode(value)}" }
        return base + (if ('?' in base) "&" else "?") + joined
    }

    fun formEncode(text: String): String = URLEncoder.encode(text, Charsets.UTF_8.name())

    /** JavaScript's `encodeURIComponent`. */
    fun encodeURIComponent(text: String): String = formEncode(text)
        .replace("+", "%20").replace("%21", "!").replace("%27", "'").replace("%28", "(").replace("%29", ")").replace("%7E", "~")

    /** The lowercased host of an http(s) URL, or null when it isn't one. */
    fun host(raw: String): String? = raw.trim().toHttpUrlOrNull()?.host?.lowercase()?.takeIf { it.isNotEmpty() }

    /** "grownyc.org" for a page on www.grownyc.org; the url itself when it won't parse. */
    fun siteName(url: String): String = host(url)?.removePrefix("www.") ?: url
}
