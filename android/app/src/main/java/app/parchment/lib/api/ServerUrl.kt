package app.parchment.lib.api

import java.net.URI

object ServerUrl {
    /** A server address as typed, or null when it isn't an http(s) URL with a host. */
    fun parse(text: String): String? {
        val trimmed = text.trim().trimEnd('/')
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrEmpty()) return null
        return trimmed
    }

    /** The address without its scheme, for labels. */
    fun display(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val port = if (uri.port != -1) ":${uri.port}" else ""
        val path = uri.path.orEmpty().takeUnless { it == "/" }.orEmpty()
        return (uri.host ?: url) + port + path
    }
}
