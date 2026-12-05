package app.parchment.router

import android.content.Intent
import app.parchment.BuildConfig
import app.parchment.components.sheet.SheetDetent

/** A sign-in state a debug launch can open at, for screenshots. */
enum class SigninPreview { Code, Servers }

/**
 * Where a debug launch opens, from `--es route <name>`, `--es sheet peek|half|full` and
 * `--es session-token <token>`. Besides app routes, `route` takes `signin-code`,
 * `signin-servers` and `account-menu`.
 */
data class LaunchOptions(
    val route: AppRoute? = null,
    val sheet: SheetDetent = SheetDetent.Peek,
    val signin: SigninPreview? = null,
    val accountMenu: Boolean = false,
    val sessionToken: String? = null,
) {
    companion object {
        fun from(intent: Intent): LaunchOptions {
            if (!BuildConfig.DEBUG) return LaunchOptions()
            val sheet = when (intent.getStringExtra("sheet")) {
                "half" -> SheetDetent.Half
                "full" -> SheetDetent.Full
                else -> SheetDetent.Peek
            }
            val route = intent.getStringExtra("route")
            return LaunchOptions(
                route = AppRoute.from(route),
                sheet = sheet,
                signin = when (route) {
                    "signin-code" -> SigninPreview.Code
                    "signin-servers" -> SigninPreview.Servers
                    else -> null
                },
                accountMenu = route == "account-menu",
                sessionToken = intent.getStringExtra("session-token"),
            )
        }
    }
}
