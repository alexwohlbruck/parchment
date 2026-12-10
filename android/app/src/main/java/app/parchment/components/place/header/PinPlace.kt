package app.parchment.components.place.header

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import app.parchment.lib.router.RoutePath
import app.parchment.router.LocalAppNavigator
import app.parchment.router.PlaceRoute
import app.parchment.services.platform.PlatformShortcuts

/** *Add to Home screen* for the open place, where the launcher can pin shortcuts and the place has a name. */
@Composable
fun rememberPinPlace(name: String?): (() -> Unit)? {
    val context = LocalContext.current
    val route = LocalAppNavigator.current.current as? PlaceRoute ?: return null
    if (name.isNullOrEmpty() || !PlatformShortcuts.canPin(context)) return null
    return { PlatformShortcuts.pin(context, RoutePath.format(route.placeKey), name) }
}
