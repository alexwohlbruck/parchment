package app.parchment.components.transit.bullets

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.ResolvedBullet
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.getRouteBulletLabel
import app.parchment.lib.transit.resolveBullet
import app.parchment.types.Coordinates
import app.parchment.types.TransitRoute

/**
 * A route's bullet as seen from [at]: Portolan's curated label, colour and shape when the pyramid covering the point
 * has one, else the feed's own (`StationRouteBullet.vue`). It draws the feed's bullet first and redraws once the
 * index lands.
 */
@Composable
fun StationRouteBullet(
    route: TransitRoute,
    at: Coordinates?,
    modifier: Modifier = Modifier,
    size: BulletSize = BulletSize.Sm,
    height: Dp = size.height,
    title: String? = null,
) {
    val bullet = rememberStationBullet(route, at)
    RouteBullet(bullet.label, bullet.color, bullet.textColor, modifier, size, bullet.shape.id, height, title)
}

/** [route]'s bullet at [at], loading the curated index for the point and following it as it lands. */
@Composable
fun rememberStationBullet(route: TransitRoute, at: Coordinates?): ResolvedBullet {
    val store = LocalAppContainer.current.portolanStore
    val t = rememberTranslate()
    val version by store.version.collectAsStateWithLifecycle()
    LaunchedEffect(at) { store.ensureBulletsAt(at) }
    return remember(route, at, version, t) {
        val name = route.shortName?.ifEmpty { null } ?: route.longName
        val curated = store.bullet(route.id, at, route.type?.let(RouteTypeValue::Gtfs), name)
        resolveBullet(curated, getRouteBulletLabel(route.shortName, route.longName, route.type, t), route.color, route.textColor)
    }
}
