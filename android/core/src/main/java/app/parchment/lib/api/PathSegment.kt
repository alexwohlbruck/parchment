package app.parchment.lib.api

import java.net.URLEncoder

/** [value] as one URL path segment. */
fun segment(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
