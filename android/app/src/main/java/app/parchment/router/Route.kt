package app.parchment.router

import app.parchment.types.SheetMeta

/** The library's entity kinds, in the web's tab order, which name both its tabs and its archives. */
enum class LibraryKind(val segment: String, val tab: AppRoute) {
    Collections("collections", AppRoute.LIBRARY_COLLECTIONS),
    Routes("routes", AppRoute.LIBRARY_ROUTES),
    Trips("trips", AppRoute.LIBRARY_TRIPS),
    Layers("layers", AppRoute.LIBRARY_LAYERS),
    Canvases("canvases", AppRoute.LIBRARY_CANVASES),
}

/** Where a route opens, like the web's route `meta` and `Map.vue`'s `isBottomSheetView`. */
enum class RouteContainer {
    /** The map root, under the dashboard sheet. */
    Dashboard,
    ContentSheet,
    SettingsDialog,

    /** Takes the whole screen: no sheets or map controls (`meta.immersive`). */
    Immersive,

    /** The map with every control and sheet hidden (`meta.hideUI`). */
    HiddenUi,

    /** A full-screen page outside the map, such as Not found. */
    Page,
}

/** A line page's query: the shown direction's label, the run being followed, and a vehicle (read here, acted on in 15d). */
data class TransitRouteQuery(val direction: String? = null, val trip: String? = null, val vehicle: String? = null)

/** A place route's query: the open tab (null for Overview) and `complex`, which the transit widget reads. */
data class PlaceQuery(val tab: String? = null, val complex: Boolean = false)

/**
 * Directions' inputs as a link carries them (`lib/directions/directions-url.ts`): `wp` and `wpid` repeat in order,
 * one `wpid` per `wp`; [mode], [sort] and [depart] are optional.
 */
data class DirectionsQuery(
    val wp: List<String> = emptyList(),
    val wpid: List<String> = emptyList(),
    val mode: String? = null,
    val sort: String? = null,
    val depart: String? = null,
)

/** The four routes that open a place. Changing only [query] keeps the same place open. */
sealed interface PlaceRoute : Route {
    val query: PlaceQuery
    fun withQuery(query: PlaceQuery): PlaceRoute

    /** The place this route opens, whatever its query. */
    val placeKey: PlaceRoute get() = withQuery(PlaceQuery())
}

/** A route and its typed params. [name] is its web route name. */
sealed interface Route {
    val name: AppRoute

    data class Offline(val from: String? = null) : Route { override val name = AppRoute.OFFLINE }
    data object Signin : Route { override val name = AppRoute.SIGNIN }
    data class OAuthConsent(val query: kotlin.collections.Map<String, String> = emptyMap()) : Route { override val name = AppRoute.OAUTH_CONSENT }
    data class LinkWatch(val code: String? = null) : Route { override val name = AppRoute.LINK_WATCH }
    data object Map : Route { override val name = AppRoute.MAP }
    data class Place(val type: String, val id: String, override val query: PlaceQuery = PlaceQuery()) : PlaceRoute {
        override val name = AppRoute.PLACE
        override fun withQuery(query: PlaceQuery) = copy(query = query)
    }
    data class PlaceProvider(val provider: String, val placeId: String, override val query: PlaceQuery = PlaceQuery()) : PlaceRoute {
        override val name = AppRoute.PLACE_PROVIDER
        override fun withQuery(query: PlaceQuery) = copy(query = query)
    }
    data class PlaceLocation(val placeName: String, val lat: Double, val lng: Double, override val query: PlaceQuery = PlaceQuery()) : PlaceRoute {
        override val name = AppRoute.PLACE_LOCATION
        override fun withQuery(query: PlaceQuery) = copy(query = query)
    }
    data class PlaceCoords(val lat: Double, val lng: Double, override val query: PlaceQuery = PlaceQuery()) : PlaceRoute {
        override val name = AppRoute.PLACE_COORDS
        override fun withQuery(query: PlaceQuery) = copy(query = query)
    }
    data object MyLocation : Route { override val name = AppRoute.MY_LOCATION }
    data class Street(val id: String) : Route { override val name = AppRoute.STREET }
    data class Directions(val query: DirectionsQuery = DirectionsQuery()) : Route { override val name = AppRoute.DIRECTIONS }

    /**
     * [sig] is the trip's signature, [pt] its snapshot token and [st] the saved trip it was opened from, beside the
     * directions query it was planned from.
     */
    data class Trip(val id: String, val query: DirectionsQuery = DirectionsQuery(), val sig: String? = null, val pt: String? = null, val st: String? = null) : Route {
        override val name = AppRoute.TRIP
    }
    data object Guidance : Route { override val name = AppRoute.GUIDANCE }
    data object RoutePreview : Route { override val name = AppRoute.ROUTE_PREVIEW }
    data class SearchResults(
        val query: String? = null,
        val categoryId: String? = null,
        val categoryName: String? = null,
        val overpassQuery: String? = null,
        val categoryIconCategory: String? = null,
        val brandKey: String? = null,
        val brandName: String? = null,
        val lat: String? = null,
        val lng: String? = null,
        /** The `sort` param, unless Best match. */
        val sort: String? = null,
        /** The `f.<id>` params, keyed with their prefix. */
        val filters: kotlin.collections.Map<String, String> = emptyMap(),
    ) : Route { override val name = AppRoute.SEARCH_RESULTS }
    data class Ask(
        val question: String? = null,
        val skill: String? = null,
        val placeId: String? = null,
        val placeName: String? = null,
        val lat: String? = null,
        val lng: String? = null,
        val thread: String? = null,
    ) : Route { override val name = AppRoute.ASK }
    data class ConnectOpenRouter(val code: String? = null, val state: String? = null) : Route { override val name = AppRoute.CONNECT_OPENROUTER }

    /** `/library` itself redirects to its first tab, so every library route is a tab. */
    data class Library(val tab: LibraryKind) : Route { override val name = tab.tab }
    data class LibraryArchive(val kind: LibraryKind) : Route { override val name = AppRoute.LIBRARY_ARCHIVE }
    /** [canvas] writes the layer into that canvas instead of the library (`?canvas=`); [imagery] starts a satellite imagery source (`?imagery=1`). */
    data class LayerEditorNew(val canvas: String? = null, val imagery: Boolean = false) : Route { override val name = AppRoute.LAYER_EDITOR_NEW }
    data class LayerEditor(val id: String, val canvas: String? = null) : Route { override val name = AppRoute.LAYER_EDITOR }
    data class CanvasEditor(val id: String) : Route { override val name = AppRoute.CANVAS_EDITOR }
    data class CanvasPublic(val token: String) : Route { override val name = AppRoute.CANVAS_PUBLIC }
    data class RoutePublic(val token: String) : Route { override val name = AppRoute.ROUTE_PUBLIC }
    data class CollectionPublic(val token: String) : Route { override val name = AppRoute.COLLECTION_PUBLIC }
    data class Collection(val id: String) : Route { override val name = AppRoute.COLLECTION }
    data object RouteBuilder : Route { override val name = AppRoute.ROUTE_BUILDER }
    data class RouteBuilderEdit(val id: String) : Route { override val name = AppRoute.ROUTE_BUILDER_EDIT }
    data class RouteDetail(val id: String) : Route { override val name = AppRoute.ROUTE_DETAIL }

    data object Settings : Route { override val name = AppRoute.SETTINGS }
    /** [section] is the page's scroll target, from `#<section>`. */
    data class Account(val section: String? = null) : Route { override val name = AppRoute.ACCOUNT }

    /** The account page's passkeys section (`/settings/account#passkeys`), a page of its own here. */
    data object Passkeys : Route { override val name = AppRoute.ACCOUNT }

    /** The account page's sessions section (`/settings/account#sessions`), a page of its own here. */
    data object Sessions : Route { override val name = AppRoute.ACCOUNT }
    data class Behavior(val section: String? = null) : Route { override val name = AppRoute.BEHAVIOR }
    data class Appearance(val section: String? = null) : Route { override val name = AppRoute.APPEARANCE }

    /** The Appearance page's imagery stack (`/settings/appearance#satellite-imagery`), a page of its own here. */
    data object SatelliteImagery : Route { override val name = AppRoute.APPEARANCE }
    data object Users : Route { override val name = AppRoute.USERS }
    data class UserDetail(val id: String) : Route { override val name = AppRoute.USER_DETAIL }
    data object Roles : Route { override val name = AppRoute.ROLES }
    data class RoleDetail(val id: String) : Route { override val name = AppRoute.ROLE_DETAIL }
    data object Permissions : Route { override val name = AppRoute.PERMISSIONS_PAGE }
    data class PermissionDetail(val id: String) : Route { override val name = AppRoute.PERMISSION_DETAIL }

    /** [section] is the page's scroll target, e.g. `vehicles` from the old `/settings/vehicles`. */
    data class NavigationSettings(val section: String? = null) : Route { override val name = AppRoute.NAVIGATION_SETTINGS }
    data class AskSettings(val section: String? = null) : Route { override val name = AppRoute.ASK_SETTINGS }
    data class Connections(val section: String? = null) : Route { override val name = AppRoute.CONNECTIONS }

    /** [capability] preselects a capability filter; [focus] seeds the search with one integration (`?integration=`). */
    data class Integrations(val capability: String? = null, val focus: String? = null) : Route { override val name = AppRoute.INTEGRATIONS }
    data object SystemIntegrations : Route { override val name = AppRoute.SYSTEM_INTEGRATIONS }
    data object Reports : Route { override val name = AppRoute.REPORTS }
    data object Developer : Route { override val name = AppRoute.DEVELOPER }

    data class Note(val id: String) : Route { override val name = AppRoute.NOTE }
    /** `/note/create?lat&lng&text&place`: the point, text to start from, and the place found on the web it's about. */
    data class NoteCreate(val lat: Double? = null, val lng: Double? = null, val text: String? = null, val place: String? = null) : Route {
        override val name = AppRoute.NOTE_CREATE
    }
    data class QuickEditNew(val lat: Double? = null, val lng: Double? = null, val place: String? = null) : Route {
        override val name = AppRoute.QUICK_EDIT_NEW
    }
    data class QuickEditElement(val type: String, val id: String, val place: String? = null) : Route { override val name = AppRoute.QUICK_EDIT_ELEMENT }
    data object Lookout : Route { override val name = AppRoute.LOOKOUT }
    data class FriendDetail(val handle: String) : Route { override val name = AppRoute.FRIEND_DETAIL }
    data class DeviceDetail(val id: String) : Route { override val name = AppRoute.DEVICE_DETAIL }
    data class TrackerDetail(val id: String) : Route { override val name = AppRoute.TRACKER_DETAIL }
    data class TransitRoute(val feedId: String, val routeId: String, val query: TransitRouteQuery = TransitRouteQuery()) : Route {
        override val name = AppRoute.TRANSIT_ROUTE
    }
    data object Dashboard : Route { override val name = AppRoute.DASHBOARD }
    /** [day] is `?day=YYYY-MM-DD`, the day to open. */
    data class Timeline(val day: String? = null) : Route { override val name = AppRoute.TIMELINE }
    data object OfflineMaps : Route { override val name = AppRoute.OFFLINE_MAPS }
    data object OfflineMapsNew : Route { override val name = AppRoute.OFFLINE_MAPS_NEW }
    data class OfflineMapsEdit(val id: String) : Route { override val name = AppRoute.OFFLINE_MAPS_EDIT }
    data class NotFound(val path: String) : Route { override val name = AppRoute.NOT_FOUND }
}

val Route.container: RouteContainer
    get() = when (this) {
        Route.Map, Route.Signin -> RouteContainer.Dashboard
        Route.Guidance, Route.RoutePreview -> RouteContainer.Immersive
        is Route.Street -> RouteContainer.HiddenUi
        is Route.OAuthConsent, is Route.LinkWatch, is Route.NotFound -> RouteContainer.Page
        Route.Settings, is Route.Account, Route.Passkeys, Route.Sessions, is Route.Behavior, is Route.Appearance, Route.SatelliteImagery, Route.Users,
        is Route.UserDetail, Route.Roles, is Route.RoleDetail, Route.Permissions, is Route.PermissionDetail,
        is Route.NavigationSettings, is Route.AskSettings, is Route.Connections, is Route.Integrations,
        Route.SystemIntegrations, Route.Reports, Route.Developer -> RouteContainer.SettingsDialog
        else -> RouteContainer.ContentSheet
    }

/** How a content view shapes its sheet, from the web's route `meta.sheet` and `Map.vue`. */
val Route.sheet: SheetMeta
    get() = when (this) {
        is Route.CanvasEditor -> SheetMeta(peekDp = 160, half = 0.4f, dismissable = false)
        is Route.Directions, is PlaceRoute, is Route.SearchResults, is Route.TransitRoute, Route.MyLocation,
        is Route.Library, is Route.LibraryArchive, Route.Lookout, is Route.Timeline, is Route.Ask, is Route.ConnectOpenRouter,
        Route.OfflineMaps, Route.OfflineMapsNew, is Route.OfflineMapsEdit, is Route.Note, is Route.NoteCreate,
        is Route.QuickEditNew, is Route.QuickEditElement, is Route.Trip,
        Route.RouteBuilder, is Route.RouteBuilderEdit, is Route.RouteDetail, is Route.LayerEditorNew, is Route.LayerEditor,
        -> SheetMeta(headerControls = true)
        else -> SheetMeta()
    }
