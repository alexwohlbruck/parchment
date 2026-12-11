package app.parchment.lib

import java.net.URI

private val LINK_SCHEMES = setOf("http", "https", "mailto", "tel")
private val SCHEME = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):")

/** [value] as a link target only when it's an absolute URL with a known-safe scheme, as the web's `safeHref`. */
fun safeHref(value: String?): String? {
    val text = value?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val scheme = SCHEME.find(text)?.groupValues?.get(1)?.lowercase() ?: return null
    if (scheme !in LINK_SCHEMES) return null
    if (scheme.startsWith("http") && runCatching { URI(text).host }.getOrNull().isNullOrEmpty()) return null
    return text
}
