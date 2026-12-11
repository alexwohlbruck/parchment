package app.parchment.lib.api

import java.net.URI

sealed interface ServerUrlCheck {
    data class Valid(val url: String) : ServerUrlCheck
    data object InvalidUrl : ServerUrlCheck
    data object InvalidProtocol : ServerUrlCheck
}

object ServerUrl {
    /** A server address as typed, checked like the web's add-server form. */
    fun validate(text: String): ServerUrlCheck {
        val trimmed = text.trim().trimEnd('/')
        val uri = runCatching { URI(trimmed) }.getOrNull()
        if (uri?.scheme == null || uri.host.isNullOrEmpty()) return ServerUrlCheck.InvalidUrl
        if (uri.scheme.lowercase() !in setOf("http", "https")) return ServerUrlCheck.InvalidProtocol
        return ServerUrlCheck.Valid(trimmed)
    }

    /** The host and port, as the web's server picker labels a server. */
    fun display(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull()
        val host = uri?.host ?: return url
        return if (uri.port != -1) "$host:${uri.port}" else host
    }
}
