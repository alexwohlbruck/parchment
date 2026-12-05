package app.parchment.router

import android.content.Intent
import app.parchment.BuildConfig
import app.parchment.components.sheet.SheetDetent

/** Where a debug launch opens, from `--es route <app-route>` and `--es sheet peek|half|full`. */
data class LaunchOptions(val route: AppRoute? = null, val sheet: SheetDetent = SheetDetent.Peek) {
    companion object {
        fun from(intent: Intent): LaunchOptions {
            if (!BuildConfig.DEBUG) return LaunchOptions()
            val sheet = when (intent.getStringExtra("sheet")) {
                "half" -> SheetDetent.Half
                "full" -> SheetDetent.Full
                else -> SheetDetent.Peek
            }
            return LaunchOptions(AppRoute.from(intent.getStringExtra("route")), sheet)
        }
    }
}
