package app.parchment.lib.layout

import app.parchment.router.AppRoute

/** The navigation rail's items on expanded windows, in the web's `DesktopNavigation` order; Settings sits at the foot. */
enum class RailDestination { Search, Directions, Ask, Library, Lookout, Timeline, OfflineMaps, Settings }

/** The rail item an open route belongs to, so the rail's selection follows the module; null on the map and elsewhere. */
fun railDestinationOf(route: AppRoute): RailDestination? = when (route) {
    AppRoute.SEARCH_RESULTS -> RailDestination.Search
    AppRoute.DIRECTIONS, AppRoute.TRIP -> RailDestination.Directions
    AppRoute.ASK -> RailDestination.Ask
    AppRoute.LIBRARY, AppRoute.LIBRARY_COLLECTIONS, AppRoute.LIBRARY_ROUTES, AppRoute.LIBRARY_LAYERS, AppRoute.LIBRARY_CANVASES,
    AppRoute.LIBRARY_TRIPS, AppRoute.LIBRARY_ARCHIVE, AppRoute.COLLECTION, AppRoute.ROUTE_DETAIL, AppRoute.ROUTE_BUILDER,
    AppRoute.ROUTE_BUILDER_EDIT, AppRoute.LAYER_EDITOR, AppRoute.LAYER_EDITOR_NEW, AppRoute.CANVAS_EDITOR -> RailDestination.Library
    AppRoute.LOOKOUT, AppRoute.FRIEND_DETAIL, AppRoute.TRACKER_DETAIL -> RailDestination.Lookout
    AppRoute.TIMELINE -> RailDestination.Timeline
    AppRoute.OFFLINE_MAPS, AppRoute.OFFLINE_MAPS_NEW, AppRoute.OFFLINE_MAPS_EDIT -> RailDestination.OfflineMaps
    AppRoute.SETTINGS, AppRoute.ACCOUNT, AppRoute.BEHAVIOR, AppRoute.APPEARANCE, AppRoute.USERS, AppRoute.USER_DETAIL, AppRoute.ROLES,
    AppRoute.ROLE_DETAIL, AppRoute.PERMISSIONS_PAGE, AppRoute.PERMISSION_DETAIL, AppRoute.NAVIGATION_SETTINGS, AppRoute.ASK_SETTINGS,
    AppRoute.CONNECTIONS, AppRoute.INTEGRATIONS, AppRoute.SYSTEM_INTEGRATIONS, AppRoute.DEVELOPER -> RailDestination.Settings
    else -> null
}
