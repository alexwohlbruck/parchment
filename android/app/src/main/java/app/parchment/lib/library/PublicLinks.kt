package app.parchment.lib.library

import app.parchment.lib.api.ServerPreset

// The web's buildPublicLinkUrl, routes.service.ts's share URL and lib/canvas/canvas-share.ts.

enum class PublicLinkKind(val segment: String) { Collection("shared"), Route("r"), Canvas("c") }

/** `<web origin>/<segment>/<token>` on [server]'s web app. */
fun publicLinkUrl(server: String, kind: PublicLinkKind, token: String): String =
    "${ServerPreset.webOriginFor(server).trimEnd('/')}/${kind.segment}/$token"

/**
 * The server a link's public endpoint lives on: Production for its web origin, or [selected] when the link came from
 * the selected server's own origin. Null for any other origin, which the app doesn't claim.
 */
fun publicLinkServer(webOrigin: String?, selected: String): String? {
    val origin = webOrigin?.trimEnd('/') ?: return selected
    ServerPreset.entries.firstOrNull { it.webOrigin.equals(origin, ignoreCase = true) }?.let { preset ->
        return if (preset == ServerPreset.Production || preset.url.equals(selected.trimEnd('/'), ignoreCase = true)) preset.url else null
    }
    return null
}
