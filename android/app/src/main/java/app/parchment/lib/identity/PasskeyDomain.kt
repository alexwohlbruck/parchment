package app.parchment.lib.identity

import app.parchment.lib.api.ServerPreset

object PasskeyDomain {
    /** The relying party the app's Digital Asset Links cover. */
    const val LINKED = "map.parchment.app"

    /** Whether passkeys can work against [server]: only the server whose relying party is [LINKED]. */
    fun isLinked(server: String): Boolean = server.trimEnd('/') == ServerPreset.Production.url
}
