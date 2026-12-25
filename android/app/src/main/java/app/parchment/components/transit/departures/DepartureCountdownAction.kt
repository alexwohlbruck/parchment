package app.parchment.components.transit.departures

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import app.parchment.LocalAppContainer
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.router.RoutePath
import app.parchment.lib.transit.BoardDeparture
import app.parchment.lib.transit.DepartureCountdown
import app.parchment.lib.transit.PortolanBullet
import app.parchment.lib.transit.departureCountdown
import app.parchment.router.LocalAppNavigator
import app.parchment.services.transit.DepartureNotification
import app.parchment.types.Coordinates
import app.parchment.types.TransitRoute

/** Counts a stop's departures down on the lock screen (23c), from the open stop page. */
@Stable
class DepartureCountdowns internal constructor(
    private val stop: String,
    private val path: () -> String,
    private val bullet: (TransitRoute) -> PortolanBullet?,
    private val notification: DepartureNotification,
    private val t: Translate,
    private val start: (DepartureCountdown) -> Unit,
) {
    private fun countdown(route: TransitRoute, headsign: String, run: BoardDeparture) =
        departureCountdown(route, headsign, run.departure, stop, path(), System.currentTimeMillis(), t, bullet(route))

    fun track(route: TransitRoute, headsign: String, run: BoardDeparture) {
        countdown(route, headsign, run)?.let(start)
    }

    /** A newer time for the run being counted down, while its stop is open. */
    fun refresh(route: TransitRoute, headsign: String, run: BoardDeparture) {
        countdown(route, headsign, run)?.let(notification::refresh)
    }
}

/**
 * Null without a stop name. Lines take their curated bullets as seen from [at]. Notifications are asked for at the
 * moment of need, by the system prompt alone.
 */
@Composable
fun rememberDepartureCountdowns(stop: String?, at: Coordinates?): DepartureCountdowns? {
    stop ?: return null
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val pending = remember { arrayOfNulls<DepartureCountdown>(1) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        pending[0]?.takeIf { granted }?.let(container.departureCountdowns::show)
        pending[0] = null
    }
    return remember(stop, at, t) {
        val bullet = { route: TransitRoute -> container.portolanStore.bullet(route, at) }
        DepartureCountdowns(stop, { RoutePath.format(navigator.current) }, bullet, container.departureCountdowns, t) { countdown ->
            val needs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            if (needs) {
                pending[0] = countdown
                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                container.departureCountdowns.show(countdown)
            }
        }
    }
}

/** Keeps a shown countdown on the latest time this board has for its run. */
@Composable
fun RefreshCountdown(countdowns: DepartureCountdowns?, route: TransitRoute, headsign: String, first: BoardDeparture?) {
    LaunchedEffect(countdowns, first) {
        if (countdowns != null && first != null) countdowns.refresh(route, headsign, first)
    }
}
