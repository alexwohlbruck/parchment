package app.parchment.lib.realtime

import java.net.URLEncoder

/** `http` becomes `ws` (so `https` becomes `wss`), one trailing `/` goes, then `/realtime?ticket=`. */
fun buildWsUrl(server: String, ticket: String): String {
    val base = server.replaceFirst(Regex("^http"), "ws").removeSuffix("/")
    return "$base/realtime?ticket=${encodeUriComponent(ticket)}"
}

/** ECMAScript's `encodeURIComponent`, which leaves `!'()*` alone and writes spaces as `%20`. */
private fun encodeUriComponent(text: String): String =
    URLEncoder.encode(text, Charsets.UTF_8.name())
        .replace("+", "%20")
        .replace("%21", "!")
        .replace("%27", "'")
        .replace("%28", "(")
        .replace("%29", ")")
        .replace("%7E", "~")
