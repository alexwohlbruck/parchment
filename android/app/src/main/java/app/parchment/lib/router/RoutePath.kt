package app.parchment.lib.router

import app.parchment.BuildConfig
import app.parchment.router.DirectionsQuery
import app.parchment.router.LibraryKind
import app.parchment.router.PlaceQuery
import app.parchment.router.Route
import app.parchment.router.TransitRouteQuery
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Turns a web path into a [Route] and back, covering every path in the web's route files
 * (`router/index.ts`, `routes/map-routes.ts`, `routes/settings-routes.ts`), their legacy
 * redirects, and the catch-all Not found.
 */
object RoutePath {
    /** [includeDeveloper] is false in release builds, where `/settings/developer` doesn't exist. */
    fun parse(url: String, includeDeveloper: Boolean = BuildConfig.LAUNCH_OPTIONS): Route {
        val hash = url.substringAfter('#', "").ifEmpty { null }
        val beforeHash = url.substringBefore('#')
        val lists = parseQueryLists(beforeHash.substringAfter('?', ""))
        val path = beforeHash.substringBefore('?')
        val segments = path.split('/').filter { it.isNotEmpty() }.map(::decode)
        return match(segments, lists, hash, includeDeveloper) ?: Route.NotFound(path.ifEmpty { "/" })
    }

    fun format(route: Route): String = when (route) {
        is Route.Offline -> "/offline" + queryString("from" to route.from)
        Route.Signin -> "/signin"
        is Route.OAuthConsent -> "/oauth/authorize" + queryString(route.query)
        is Route.LinkWatch -> "/link" + queryString("code" to route.code)
        Route.Map -> "/"
        is Route.Place -> path("place", route.type, route.id) + placeQuery(route.query)
        is Route.PlaceProvider -> path("place", "provider", route.provider, route.placeId) + placeQuery(route.query)
        is Route.PlaceLocation -> path("place", "location", route.placeName, route.lat.formatted(), route.lng.formatted()) + placeQuery(route.query)
        is Route.PlaceCoords -> path("place", "coords", route.lat.formatted(), route.lng.formatted()) + placeQuery(route.query)
        Route.MyLocation -> "/location"
        is Route.Street -> path("street", route.id)
        is Route.Directions -> "/directions" + directionsQuery(route.query)
        is Route.Trip -> path("directions", "trip", route.id) + directionsQuery(route.query, "sig" to route.sig, "pt" to route.pt, "st" to route.st)
        Route.Guidance -> "/navigate"
        Route.RoutePreview -> "/navigate/preview"
        is Route.SearchResults -> "/search" + queryString(
            "q" to route.query,
            "categoryId" to route.categoryId,
            "categoryName" to route.categoryName,
            "overpassQuery" to route.overpassQuery,
            "categoryIconCategory" to route.categoryIconCategory,
            "brandKey" to route.brandKey,
            "brandName" to route.brandName,
            "lat" to route.lat,
            "lng" to route.lng,
            "sort" to route.sort,
            *route.filters.toList().toTypedArray(),
        )
        is Route.Ask -> "/ask" + queryString(
            "q" to route.question,
            "skill" to route.skill,
            "place" to route.placeId,
            "name" to route.placeName,
            "lat" to route.lat,
            "lng" to route.lng,
            "thread" to route.thread,
        )
        is Route.ConnectOpenRouter -> "/connect/openrouter" + queryString("code" to route.code, "state" to route.state)
        is Route.Library -> path("library", route.tab.segment)
        is Route.LibraryArchive -> path("library", "archive", route.kind.segment)
        is Route.LayerEditorNew -> "/layers/new" + queryString("canvas" to route.canvas, "imagery" to "1".takeIf { route.imagery })
        is Route.LayerEditor -> path("layers", route.id, "edit") + queryString("canvas" to route.canvas)
        is Route.CanvasEditor -> path("canvases", route.id)
        is Route.CanvasPublic -> path("c", route.token)
        is Route.RoutePublic -> path("r", route.token)
        is Route.CollectionPublic -> path("shared", route.token)
        is Route.Collection -> path("library", "collections", route.id)
        Route.RouteBuilder -> "/routes/new"
        is Route.RouteBuilderEdit -> path("routes", route.id, "edit")
        is Route.RouteDetail -> path("routes", route.id)
        Route.Settings -> "/settings"
        is Route.Account -> "/settings/account" + hash(route.section)
        Route.Passkeys -> "/settings/account#$PASSKEYS_SECTION"
        Route.Sessions -> "/settings/account#$SESSIONS_SECTION"
        is Route.Behavior -> "/settings/behavior" + hash(route.section)
        is Route.Appearance -> "/settings/appearance" + hash(route.section)
        Route.SatelliteImagery -> "/settings/appearance#$IMAGERY_SECTION"
        Route.Users -> "/settings/users"
        is Route.UserDetail -> path("settings", "users", route.id)
        Route.Roles -> "/settings/roles"
        is Route.RoleDetail -> path("settings", "roles", route.id)
        Route.Permissions -> "/settings/permissions"
        is Route.PermissionDetail -> path("settings", "permissions", route.id)
        is Route.NavigationSettings -> "/settings/navigation" + hash(route.section)
        is Route.AskSettings -> "/settings/ask" + hash(route.section)
        is Route.Connections -> "/settings/connections" + hash(route.section)
        is Route.Integrations -> "/settings/integrations" + queryString("capability" to route.capability, "integration" to route.focus)
        Route.SystemIntegrations -> "/settings/system-integrations"
        Route.Reports -> "/settings/reports"
        Route.Developer -> "/settings/developer"
        is Route.Note -> path("note", route.id)
        is Route.NoteCreate -> "/note/create" + queryString(
            "lat" to route.lat?.toString(), "lng" to route.lng?.toString(), "text" to route.text, "place" to route.place,
        )
        is Route.QuickEditNew -> "/edit/new" + queryString("lat" to route.lat?.toString(), "lng" to route.lng?.toString(), "place" to route.place)
        is Route.QuickEditElement -> path("edit", route.type, route.id) + queryString("place" to route.place)
        Route.Lookout -> "/lookout"
        is Route.FriendDetail -> path("lookout", "friend", route.handle)
        is Route.DeviceDetail -> path("lookout", "device", route.id)
        is Route.TrackerDetail -> path("lookout", "tracker", route.id)
        is Route.TransitRoute -> path("transit", "route", route.feedId, route.routeId) +
            queryString("direction" to route.query.direction, "vehicle" to route.query.vehicle, "trip" to route.query.trip)
        Route.Dashboard -> "/dashboard"
        is Route.Timeline -> "/timeline" + queryString("day" to route.day)
        Route.OfflineMaps -> "/offline-maps"
        Route.OfflineMapsNew -> "/offline-maps/new"
        is Route.OfflineMapsEdit -> path("offline-maps", route.id, "edit")
        is Route.NotFound -> route.path
    }

    private fun match(
        segments: List<String>,
        lists: Map<String, List<String>>,
        hash: String?,
        includeDeveloper: Boolean,
    ): Route? {
        val s = segments
        // Like vue-router, a repeated name reads as its first value except where a route takes the list.
        val query = lists.mapValues { it.value.first() }
        fun at(vararg literals: String?) = s.matches(*literals)

        return when {
            s.isEmpty() -> Route.Map
            at("signin") -> Route.Signin
            at("oauth", "authorize") -> Route.OAuthConsent(query)
            at("link") -> Route.LinkWatch(query["code"])
            at("offline") -> Route.Offline(query["from"])
            at("dashboard") -> Route.Dashboard
            at("directions") -> Route.Directions(directionsQuery(lists))
            at("directions", "trip", null) -> Route.Trip(s[2], directionsQuery(lists), query["sig"], query["pt"], query["st"])
            at("search") -> Route.SearchResults(
                query["q"],
                query["categoryId"],
                query["categoryName"],
                query["overpassQuery"],
                query["categoryIconCategory"],
                query["brandKey"],
                query["brandName"],
                query["lat"],
                query["lng"],
                query["sort"],
                query.filterKeys { it.startsWith("f.") },
            )
            at("connect", "openrouter") -> Route.ConnectOpenRouter(query["code"], query["state"])
            at("ask") -> Route.Ask(
                question = query["q"],
                skill = query["skill"],
                placeId = query["place"],
                placeName = query["name"],
                lat = query["lat"],
                lng = query["lng"],
                thread = query["thread"],
            )
            at("navigate") -> Route.Guidance
            at("navigate", "preview") -> Route.RoutePreview
            at("place", "provider", null, null) -> Route.PlaceProvider(s[2], s[3], placeQuery(query))
            // A Pelias id holds slashes (`openaddresses:address:us/ny/…`), which a link may leave unencoded.
            s.size > 4 && s.take(2).matches("place", "provider") -> Route.PlaceProvider(s[2], s.drop(3).joinToString("/"), placeQuery(query))
            at("place", "location", null, null, null) -> coordinates(s[3], s[4])?.let { (lat, lng) -> Route.PlaceLocation(s[2], lat, lng, placeQuery(query)) }
            at("place", "coords", null, null) -> coordinates(s[2], s[3])?.let { (lat, lng) -> Route.PlaceCoords(lat, lng, placeQuery(query)) }
            at("place", null, null) -> Route.Place(s[1], s[2], placeQuery(query))
            at("location") -> Route.MyLocation
            at("transit", "route", null, null) -> Route.TransitRoute(
                s[2], s[3],
                TransitRouteQuery(query["direction"]?.ifEmpty { null }, query["trip"]?.ifEmpty { null }, query["vehicle"]?.ifEmpty { null }),
            )
            at("note", "create") -> Route.NoteCreate(query["lat"]?.toDoubleOrNull(), query["lng"]?.toDoubleOrNull(), query["text"], query["place"])
            at("note", null) -> Route.Note(s[1])
            at("edit", "new") -> Route.QuickEditNew(query["lat"]?.toDoubleOrNull(), query["lng"]?.toDoubleOrNull(), query["place"])
            at("edit", null, null) -> quickEditElement(s[1], s[2], query["place"])
            at("library") -> Route.Library(LibraryKind.Collections)
            at("library", "archive", null) -> libraryKind(s[2])?.let(Route::LibraryArchive)
            at("library", "collections", null) -> Route.Collection(s[2])
            at("library", null) -> libraryKind(s[1])?.let(Route::Library)
            at("layers", "new") -> Route.LayerEditorNew(query["canvas"], query["imagery"] != null)
            at("layers", null, "edit") -> Route.LayerEditor(s[1], query["canvas"])
            at("canvases", null) -> Route.CanvasEditor(s[1])
            at("c", null) -> Route.CanvasPublic(s[1])
            at("r", null) -> Route.RoutePublic(s[1])
            at("shared", null) -> Route.CollectionPublic(s[1])
            at("routes", "new") -> Route.RouteBuilder
            at("routes", null, "edit") -> Route.RouteBuilderEdit(s[1])
            at("routes", null) -> Route.RouteDetail(s[1])
            at("lookout") || at("friends") || at("trackers") -> Route.Lookout
            at("lookout", "friend", null) -> Route.FriendDetail(s[2])
            at("friends", null) -> Route.FriendDetail(s[1])
            at("lookout", "device", null) -> Route.DeviceDetail(s[2])
            at("lookout", "tracker", null) -> Route.TrackerDetail(s[2])
            at("trackers", null) -> Route.TrackerDetail(s[1])
            at("timeline") -> Route.Timeline(query["day"]?.ifEmpty { null })
            at("offline-maps") -> Route.OfflineMaps
            at("offline-maps", "new") -> Route.OfflineMapsNew
            at("offline-maps", null, "edit") -> Route.OfflineMapsEdit(s[1])
            at("street", null) -> Route.Street(s[1])
            s.first().equals("settings", ignoreCase = true) -> settings(s.drop(1), hash, query, includeDeveloper)
            else -> null
        }
    }

    private fun settings(s: List<String>, hash: String?, query: Map<String, String>, includeDeveloper: Boolean): Route? {
        fun at(vararg literals: String?) = s.matches(*literals)

        return when {
            s.isEmpty() -> Route.Settings
            at("account") -> when (hash) {
                PASSKEYS_SECTION -> Route.Passkeys
                SESSIONS_SECTION -> Route.Sessions
                else -> Route.Account(hash)
            }
            at("behavior") -> Route.Behavior(hash)
            at("appearance") || at("map") -> if (hash == IMAGERY_SECTION) Route.SatelliteImagery else Route.Appearance(hash)
            at("navigation") -> Route.NavigationSettings(hash)
            at("vehicles") -> Route.NavigationSettings(VEHICLES_SECTION)
            at("ask") -> Route.AskSettings(hash)
            at("connections") -> Route.Connections(hash)
            at("users") -> when (hash) {
                ROLES_SECTION -> Route.Roles
                PERMISSIONS_SECTION -> Route.Permissions
                else -> Route.Users
            }
            at("users", null) -> Route.UserDetail(s[1])
            at("roles") -> Route.Roles
            at("roles", null) -> Route.RoleDetail(s[1])
            at("permissions") -> Route.Permissions
            at("permissions", null) -> Route.PermissionDetail(s[1])
            at("integrations") -> Route.Integrations(query["capability"], query["integration"])
            at("system-integrations") -> Route.SystemIntegrations
            at("reports") -> Route.Reports
            at("developer") && includeDeveloper -> Route.Developer
            else -> null
        }
    }

    /** Literal segments match case-insensitively, as in vue-router; null matches any param. */
    private fun List<String>.matches(vararg literals: String?) =
        size == literals.size && literals.withIndex().all { (i, literal) -> literal == null || this[i].equals(literal, ignoreCase = true) }

    private val OSM_ELEMENT_TYPES = setOf("node", "way", "relation")
    private val DIGITS = Regex("\\d+")

    /** `/edit/:type(node|way|relation)/:id(\d+)` */
    private fun quickEditElement(type: String, id: String, place: String?) =
        if (type in OSM_ELEMENT_TYPES && id.matches(DIGITS)) Route.QuickEditElement(type, id, place) else null

    private fun libraryKind(segment: String) = LibraryKind.entries.find { it.segment == segment }

    private fun coordinates(lat: String, lng: String): Pair<Double, Double>? {
        return (lat.toDoubleOrNull() ?: return null) to (lng.toDoubleOrNull() ?: return null)
    }

    private fun Double.formatted() = if (this % 1.0 == 0.0) toLong().toString() else toString()

    private fun placeQuery(query: Map<String, String>) = PlaceQuery(query["tab"]?.takeIf { it.isNotEmpty() }, query["complex"] != null)

    private fun placeQuery(query: PlaceQuery) = queryString("tab" to query.tab, "complex" to "1".takeIf { query.complex })

    private fun hash(section: String?) = section?.let { "#$it" }.orEmpty()

    private fun path(vararg segments: String) = segments.joinToString("/", prefix = "/") { encode(it) }

    private fun queryString(vararg params: Pair<String, String?>): String =
        queryString(params.mapNotNull { (key, value) -> value?.let { key to it } }.toMap())

    private fun queryString(params: Map<String, String>): String =
        if (params.isEmpty()) "" else params.entries.joinToString("&", prefix = "?") { (key, value) -> "${encode(key)}=${encode(value)}" }

    /** Every value of each name, in the order the query lists them. */
    private fun parseQueryLists(query: String): Map<String, List<String>> =
        query.split('&').filter { it.isNotEmpty() }
            .map { pair -> decodeQuery(pair.substringBefore('=')) to decodeQuery(pair.substringAfter('=', "")) }
            .groupBy({ it.first }, { it.second })

    private fun directionsQuery(lists: Map<String, List<String>>) = DirectionsQuery(
        wp = lists["wp"].orEmpty(),
        wpid = lists["wpid"].orEmpty(),
        mode = lists["mode"]?.first(),
        sort = lists["sort"]?.first(),
        depart = lists["depart"]?.first(),
    )

    /** `wp` and `wpid` repeat in order, then the single values. */
    private fun directionsQuery(query: DirectionsQuery, vararg extra: Pair<String, String?>): String {
        val params = query.wp.map { "wp" to it } + query.wpid.map { "wpid" to it } +
            listOf("mode" to query.mode, "sort" to query.sort, "depart" to query.depart, *extra).mapNotNull { (key, value) -> value?.let { key to it } }
        return if (params.isEmpty()) "" else params.joinToString("&", prefix = "?") { (key, value) -> "${encode(key)}=${encode(value)}" }
    }

    private fun encode(value: String) = URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")

    // A path segment keeps a literal "+", unlike a query value.
    private fun decode(segment: String) = URLDecoder.decode(segment.replace("+", "%2B"), Charsets.UTF_8.name())

    private fun decodeQuery(value: String) = URLDecoder.decode(value, Charsets.UTF_8.name())

    private const val PASSKEYS_SECTION = "passkeys"
    private const val SESSIONS_SECTION = "sessions"
    private const val ROLES_SECTION = "roles"
    private const val PERMISSIONS_SECTION = "permissions"
    private const val IMAGERY_SECTION = "satellite-imagery"
    private const val VEHICLES_SECTION = "vehicles"
}
