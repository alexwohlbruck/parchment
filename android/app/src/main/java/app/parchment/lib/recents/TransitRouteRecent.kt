package app.parchment.lib.recents

// The web's lib/recents/transit-route-recent.ts.

private val ROUTE_MODE_ICONS = mapOf("bus" to "Bus", "ferry" to "Ship")

/**
 * A transit line as a recent place, with the search hit's `transit-route/<feedId>:<routeId>` id so it dedupes with
 * that hit and routes back through `getPlaceRoute`. [routeTypeKey] is the web's `getRouteTypeKey(routeType)`.
 */
fun transitRouteToRecentPlace(
    feedId: String,
    routeId: String,
    routeShortName: String?,
    routeLongName: String?,
    routeColor: String?,
    routeTextColor: String?,
    agencyName: String?,
    routeTypeKey: String,
    now: Long = System.currentTimeMillis(),
): RecentPlaceEntry {
    val shortName = routeShortName?.trim()?.takeIf { it.isNotEmpty() }
    return RecentPlaceEntry(
        id = "transit-route/$feedId:$routeId",
        title = routeLongName?.trim()?.takeIf { it.isNotEmpty() } ?: shortName ?: routeId,
        subtitle = agencyName?.takeIf { it.isNotEmpty() },
        icon = ROUTE_MODE_ICONS[routeTypeKey] ?: "TrainFront",
        bullet = shortName?.let { RouteBulletStyle(it, routeColor, routeTextColor) },
        at = now,
    )
}
