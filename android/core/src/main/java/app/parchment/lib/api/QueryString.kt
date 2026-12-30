package app.parchment.lib.api

import java.net.URLEncoder

/** A URL query from pairs, each value percent-encoded with spaces as `%20`. */
fun queryString(params: Iterable<Pair<String, String>>): String =
    params.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode(v, Charsets.UTF_8.name()).replace("+", "%20")}" }

fun queryString(vararg params: Pair<String, String>): String = queryString(params.asIterable())

fun queryString(params: Map<String, String>): String = queryString(params.toList())
