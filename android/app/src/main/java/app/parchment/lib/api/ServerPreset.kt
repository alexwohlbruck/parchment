package app.parchment.lib.api

/** [webOrigin] serves the web app's static files, which the map's styles, sprites and glyphs come from. */
enum class ServerPreset(val url: String, val webOrigin: String) {
    Production("https://api.parchment.app", "https://map.parchment.app"),
    Development("http://10.0.2.2:5000", "http://10.0.2.2:5173");

    companion object {
        /** A server the user added has no web origin of its own, so it uses Production's. */
        fun webOriginFor(server: String): String =
            entries.find { it.url == server.trimEnd('/') }?.webOrigin ?: Production.webOrigin
    }
}
