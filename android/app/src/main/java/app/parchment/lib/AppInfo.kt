package app.parchment.lib

import app.parchment.BuildConfig
import app.parchment.lib.api.ServerPreset

object AppInfo {
    const val NAME = "Parchment Maps"
    const val NAME_SHORT = "Parchment"
    const val VERSION = BuildConfig.VERSION_NAME
    val defaultServer = if (BuildConfig.DEBUG) ServerPreset.Development else ServerPreset.Production
}
