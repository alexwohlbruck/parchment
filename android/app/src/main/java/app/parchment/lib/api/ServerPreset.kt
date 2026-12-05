package app.parchment.lib.api

enum class ServerPreset(val url: String) {
    Production("https://api.parchment.app"),
    Development("http://10.0.2.2:5000"),
}
