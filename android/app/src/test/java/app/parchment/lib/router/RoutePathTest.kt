package app.parchment.lib.router

import app.parchment.router.DirectionsQuery
import app.parchment.router.LibraryKind
import app.parchment.router.PlaceQuery
import app.parchment.router.Route
import app.parchment.router.TransitRouteQuery
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every path in the web's `router/index.ts`, `routes/map-routes.ts` and `routes/settings-routes.ts`. */
class RoutePathTest {
    private val routes = mapOf(
        "/" to Route.Map,
        "/signin" to Route.Signin,
        "/oauth/authorize?client_id=cli&redirect_uri=http%3A%2F%2Flocalhost" to
            Route.OAuthConsent(mapOf("client_id" to "cli", "redirect_uri" to "http://localhost")),
        "/link" to Route.LinkWatch(),
        "/link?code=ABCDEF" to Route.LinkWatch("ABCDEF"),
        "/offline" to Route.Offline(),
        "/offline?from=%2Flibrary" to Route.Offline("/library"),
        "/dashboard" to Route.Dashboard,
        "/directions" to Route.Directions(),
        "/search?q=coffee%20shop&categoryId=amenity%2Fcafe" to Route.SearchResults(query = "coffee shop", categoryId = "amenity/cafe"),
        "/search?categoryId=amenity%2Fcafe&categoryName=Coffeehouse&categoryIconCategory=food_and_drink" to
            Route.SearchResults(categoryId = "amenity/cafe", categoryName = "Coffeehouse", categoryIconCategory = "food_and_drink"),
        "/connect/openrouter" to Route.ConnectOpenRouter(),
        "/connect/openrouter?code=abc&state=s" to Route.ConnectOpenRouter("abc", "s"),
        "/ask?q=Where&place=node%2F1&name=Caf%C3%A9&lat=35.2&lng=-80.8" to
            Route.Ask(question = "Where", placeId = "node/1", placeName = "Café", lat = "35.2", lng = "-80.8"),
        "/directions/trip/t1" to Route.Trip("t1"),
        "/navigate" to Route.Guidance,
        "/navigate/preview" to Route.RoutePreview,
        "/place/node/1" to Route.Place("node", "1"),
        "/place/provider/google/abc" to Route.PlaceProvider("google", "abc"),
        "/place/location/Home%20base/35.2/-80.8" to Route.PlaceLocation("Home base", 35.2, -80.8),
        "/place/coords/35.2/-80.8" to Route.PlaceCoords(35.2, -80.8),
        "/place/way/7?tab=related%3Achildren" to Route.Place("way", "7", PlaceQuery(tab = "related:children")),
        "/place/node/1?tab=reviews&complex=1" to Route.Place("node", "1", PlaceQuery(tab = "reviews", complex = true)),
        "/search?brandKey=Q38076&brandName=McDonald%27s&lat=35.2&lng=-80.8" to
            Route.SearchResults(brandKey = "Q38076", brandName = "McDonald's", lat = "35.2", lng = "-80.8"),
        "/search?categoryId=amenity%2Fcafe&sort=distance&f.hours=now&f.tag%3Aoutdoor_seating=1" to
            Route.SearchResults(categoryId = "amenity/cafe", sort = "distance", filters = mapOf("f.hours" to "now", "f.tag:outdoor_seating" to "1")),
        "/location" to Route.MyLocation,
        "/transit/route/cats/9" to Route.TransitRoute("cats", "9"),
        "/transit/route/cats/9?direction=To%20Uptown&trip=55" to Route.TransitRoute("cats", "9", TransitRouteQuery(direction = "To Uptown", trip = "55")),
        "/note/create" to Route.NoteCreate(),
        "/note/create?lat=35.2&lng=-80.8&text=Hi&place=web%2F1" to Route.NoteCreate(35.2, -80.8, "Hi", "web/1"),
        "/edit/new" to Route.QuickEditNew(),
        "/edit/new?lat=35.2&lng=-80.8" to Route.QuickEditNew(35.2, -80.8),
        "/edit/node/7?place=web%2F1" to Route.QuickEditElement("node", "7", "web/1"),
        "/edit/way/42" to Route.QuickEditElement("way", "42"),
        "/note/7" to Route.Note("7"),
        "/library/collections" to Route.Library(LibraryKind.Collections),
        "/library/routes" to Route.Library(LibraryKind.Routes),
        "/library/layers" to Route.Library(LibraryKind.Layers),
        "/library/canvases" to Route.Library(LibraryKind.Canvases),
        "/library/trips" to Route.Library(LibraryKind.Trips),
        "/library/archive/collections" to Route.LibraryArchive(LibraryKind.Collections),
        "/library/archive/trips" to Route.LibraryArchive(LibraryKind.Trips),
        "/library/collections/c1" to Route.Collection("c1"),
        "/layers/new" to Route.LayerEditorNew(),
        "/layers/l1/edit" to Route.LayerEditor("l1"),
        "/layers/new?canvas=c1" to Route.LayerEditorNew("c1"),
        "/layers/new?imagery=1" to Route.LayerEditorNew(imagery = true),
        "/layers/cl1/edit?canvas=c1" to Route.LayerEditor("cl1", "c1"),
        "/canvases/cv1" to Route.CanvasEditor("cv1"),
        "/c/tok" to Route.CanvasPublic("tok"),
        "/r/tok" to Route.RoutePublic("tok"),
        "/shared/tok" to Route.CollectionPublic("tok"),
        "/routes/new" to Route.RouteBuilder,
        "/routes/r1/edit" to Route.RouteBuilderEdit("r1"),
        "/routes/r1" to Route.RouteDetail("r1"),
        "/lookout" to Route.Lookout,
        "/lookout/friend/ada" to Route.FriendDetail("ada"),
        "/lookout/device/d1" to Route.DeviceDetail("d1"),
        "/lookout/tracker/v1" to Route.TrackerDetail("v1"),
        "/timeline" to Route.Timeline(),
        "/timeline?day=2026-11-02" to Route.Timeline("2026-11-02"),
        "/offline-maps" to Route.OfflineMaps,
        "/offline-maps/new" to Route.OfflineMapsNew,
        "/offline-maps/o1/edit" to Route.OfflineMapsEdit("o1"),
        "/street/s1" to Route.Street("s1"),
        "/settings" to Route.Settings,
        "/settings/account" to Route.Account(),
        "/settings/account#passkeys" to Route.Passkeys,
        "/settings/appearance#satellite-imagery" to Route.SatelliteImagery,
        "/settings/account#sessions" to Route.Sessions,
        "/settings/account#user" to Route.Account("user"),
        "/settings/behavior" to Route.Behavior(),
        "/settings/behavior#units" to Route.Behavior("units"),
        "/settings/appearance" to Route.Appearance(),
        "/settings/appearance#configuration" to Route.Appearance("configuration"),
        "/settings/navigation" to Route.NavigationSettings(),
        "/settings/navigation#vehicles" to Route.NavigationSettings("vehicles"),
        "/settings/ask" to Route.AskSettings(),
        "/settings/ask#ask-data" to Route.AskSettings("ask-data"),
        "/settings/connections" to Route.Connections(),
        "/settings/connections#access-tokens" to Route.Connections("access-tokens"),
        "/settings/users" to Route.Users,
        "/settings/users/u1" to Route.UserDetail("u1"),
        "/settings/roles" to Route.Roles,
        "/settings/roles/admin" to Route.RoleDetail("admin"),
        "/settings/permissions" to Route.Permissions,
        "/settings/permissions/p1" to Route.PermissionDetail("p1"),
        "/settings/integrations" to Route.Integrations(),
        "/settings/integrations?capability=locationHistory" to Route.Integrations(capability = "locationHistory"),
        "/settings/integrations?integration=dawarich" to Route.Integrations(focus = "dawarich"),
        "/settings/system-integrations" to Route.SystemIntegrations,
        "/settings/reports" to Route.Reports,
        "/settings/developer" to Route.Developer,
    )

    @Test
    fun `parses every web path`() {
        routes.forEach { (path, route) -> assertEquals(path, route, RoutePath.parse(path)) }
    }

    @Test
    fun `formats every route back to its path`() {
        routes.forEach { (path, route) -> assertEquals(path, RoutePath.parse(RoutePath.format(route)), RoutePath.parse(path)) }
        routes.filterKeys { '?' !in it }.forEach { (path, route) -> assertEquals(path, RoutePath.format(route)) }
    }

    @Test
    fun `an address link keeps the slashes in its Pelias id`() {
        val address = Route.PlaceProvider("pelias", "openaddresses:address:us/ny/city_of_new_york:0a3fe1b92ed7d1fa")
        assertEquals(address, RoutePath.parse("/place/provider/pelias/openaddresses:address:us/ny/city_of_new_york:0a3fe1b92ed7d1fa"))
        assertEquals(address, RoutePath.parse(RoutePath.format(address)))
    }

    @Test
    fun `the users page's sections open their own pages`() {
        assertEquals(Route.Roles, RoutePath.parse("/settings/users#roles"))
        assertEquals(Route.Permissions, RoutePath.parse("/settings/users#permissions"))
    }

    @Test
    fun `every web route name is reachable`() {
        val reached = routes.values.map { it.name }.toSet() + RoutePath.parse("/nope").name
        assertEquals(app.parchment.router.AppRoute.entries.toSet() - app.parchment.router.AppRoute.LIBRARY, reached)
    }

    @Test
    fun `follows the web's legacy redirects`() {
        val redirects = mapOf(
            "/library" to Route.Library(LibraryKind.Collections),
            "/friends" to Route.Lookout,
            "/friends/ada" to Route.FriendDetail("ada"),
            "/trackers" to Route.Lookout,
            "/trackers/v1" to Route.TrackerDetail("v1"),
            "/settings/map" to Route.Appearance(),
            "/settings/vehicles" to Route.NavigationSettings("vehicles"),
        )
        redirects.forEach { (path, route) -> assertEquals(path, route, RoutePath.parse(path)) }
    }

    @Test
    fun `anything else is not found`() {
        listOf(
            "/nope",
            "/place/node",
            "/edit/street/1",
            "/edit/node/abc",
            "/library/archive/places",
            "/library/everything",
            "/place/coords/north/west",
            "/settings/nope",
        ).forEach { path -> assertEquals(path, Route.NotFound(path), RoutePath.parse(path)) }
    }

    @Test
    fun `the developer page only exists in debug builds`() {
        assertEquals(Route.NotFound("/settings/developer"), RoutePath.parse("/settings/developer", includeDeveloper = false))
    }

    @Test
    fun `tolerates trailing slashes and letter case like vue-router`() {
        assertEquals(Route.Directions(), RoutePath.parse("/directions/"))
        assertEquals(Route.Place("node", "1"), RoutePath.parse("/Place/node/1"))
    }

    @Test
    fun `encodes params that need it`() {
        assertEquals("/place/location/Caf%C3%A9%20%2F%20bar/1.5/2", RoutePath.format(Route.PlaceLocation("Café / bar", 1.5, 2.0)))
        assertEquals("/search?q=a%26b", RoutePath.format(Route.SearchResults(query = "a&b")))
    }

    @Test
    fun `keeps repeated directions params in order and writes them back so`() {
        val path = "/directions?wp=35.2271%2C-80.8431%2CUptown&wp=35.2258%2C-80.8528%2CStadium&wpid=&wpid=osm%2Fway%2F1&mode=walking"
        val route = RoutePath.parse(path)
        assertEquals(
            Route.Directions(DirectionsQuery(listOf("35.2271,-80.8431,Uptown", "35.2258,-80.8528,Stadium"), listOf("", "osm/way/1"), mode = "walking")),
            route,
        )
        assertEquals(path, RoutePath.format(route))
    }

    @Test
    fun `a trip carries its directions query, signature and snapshot`() {
        val path = "/directions/trip/t1?wp=1%2C2&wp=3%2C4&sig=walk&pt=abc"
        assertEquals(Route.Trip("t1", DirectionsQuery(listOf("1,2", "3,4")), sig = "walk", pt = "abc"), RoutePath.parse(path))
        assertEquals(path, RoutePath.format(RoutePath.parse(path)))
    }
}
