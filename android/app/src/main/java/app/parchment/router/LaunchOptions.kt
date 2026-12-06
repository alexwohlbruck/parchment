package app.parchment.router

import android.content.Intent
import app.parchment.BuildConfig
import app.parchment.components.sheet.SheetDetent
import app.parchment.lib.map.MapCamera
import app.parchment.lib.router.RoutePath

/** A sign-in state a debug launch can open at, for screenshots. */
enum class SigninPreview { Code, Servers }

/** How a debug launch overrides 3D terrain: off, or off and on every 4 seconds. */
enum class TerrainPreview { Off, Cycle }

/** Shorthands `--route` keeps from before `--url`, each a web path. */
private val ROUTE_SHORTHANDS = mapOf(
    "settings" to "/settings",
    "appearance" to "/settings/appearance",
    "passkeys" to "/settings/account#passkeys",
)

/**
 * Where a debug launch opens, from `--es url <path>` (any web path), `--es route <name>`,
 * `--es sheet peek|half|full`, `--es session-token <token>`, `--es server <url>` and
 * `--es camera <lat>,<lng>,<zoom>[,<bearing>,<pitch>]`, `--ez pitch-cycle true` and `--es terrain off|cycle`. Besides `settings`,
 * `appearance` and `passkeys`, `route` takes `signin-code`, `signin-servers`, `account-menu` and `item-icons`, the
 * icon gallery.
 */
data class LaunchOptions(
    val route: Route? = null,
    val sheet: SheetDetent = SheetDetent.Peek,
    val signin: SigninPreview? = null,
    val accountMenu: Boolean = false,
    val itemIconGallery: Boolean = false,
    val sessionToken: String? = null,
    val server: String? = null,
    val camera: MapCamera? = null,
    val pitchCycle: Boolean = false,
    val terrain: TerrainPreview? = null,
) {
    companion object {
        fun from(intent: Intent): LaunchOptions {
            if (!BuildConfig.DEBUG) return LaunchOptions()
            val sheet = when (intent.getStringExtra("sheet")) {
                "half" -> SheetDetent.Half
                "full" -> SheetDetent.Full
                else -> SheetDetent.Peek
            }
            val routeName = intent.getStringExtra("route")
            val path = intent.getStringExtra("url") ?: ROUTE_SHORTHANDS[routeName]
            return LaunchOptions(
                route = path?.let { RoutePath.parse(it, includeDeveloper = BuildConfig.DEBUG) },
                sheet = sheet,
                signin = when (routeName) {
                    "signin-code" -> SigninPreview.Code
                    "signin-servers" -> SigninPreview.Servers
                    else -> null
                },
                accountMenu = routeName == "account-menu",
                itemIconGallery = routeName == "item-icons",
                sessionToken = intent.getStringExtra("session-token"),
                server = intent.getStringExtra("server"),
                camera = intent.getStringExtra("camera")?.let(MapCamera::parse),
                pitchCycle = intent.getBooleanExtra("pitch-cycle", false),
                terrain = when (intent.getStringExtra("terrain")) {
                    "off" -> TerrainPreview.Off
                    "cycle" -> TerrainPreview.Cycle
                    else -> null
                },
            )
        }
    }
}
