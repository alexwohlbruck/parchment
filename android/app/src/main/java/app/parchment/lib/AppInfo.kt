package app.parchment.lib

import app.parchment.BuildConfig
import app.parchment.lib.api.ServerPreset

object AppInfo {
    const val NAME = "Parchment Maps"
    const val NAME_SHORT = "Parchment"
    const val VERSION = BuildConfig.VERSION_NAME
    val defaultServer = if (BuildConfig.DEBUG) ServerPreset.Development else ServerPreset.Production

    /** Always listed in the server picker and never removable. */
    val presetServers = if (BuildConfig.DEBUG) listOf(ServerPreset.Production, ServerPreset.Development) else listOf(ServerPreset.Production)
}
