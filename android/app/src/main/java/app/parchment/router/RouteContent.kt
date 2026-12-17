package app.parchment.router

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.settings.AdminAccess
import app.parchment.types.IntegrationScope
import app.parchment.views.NotFound
import app.parchment.views.ViewUnavailable
import app.parchment.views.ask.Ask
import app.parchment.views.ask.ConnectOpenRouter
import app.parchment.views.auth.LinkWatch
import app.parchment.views.auth.OAuthConsent
import app.parchment.views.dashboard.Dashboard
import app.parchment.views.devices.DeviceDetail
import app.parchment.views.directions.Directions
import app.parchment.views.directions.TripDetail
import app.parchment.views.friends.FriendDetail
import app.parchment.views.guidance.Guidance
import app.parchment.views.guidance.RoutePreview
import app.parchment.views.library.Archive
import app.parchment.views.library.Library
import app.parchment.views.library.canvas.CanvasEditor
import app.parchment.views.library.canvas.PublicCanvas
import app.parchment.views.library.collections.Collection
import app.parchment.views.library.collections.PublicCollection
import app.parchment.views.library.layers.LayerEditor
import app.parchment.views.library.routes.PublicRoute
import app.parchment.views.library.routes.RouteBuilder
import app.parchment.views.library.routes.RouteDetail
import app.parchment.views.lookout.Lookout
import app.parchment.views.mylocation.MyLocation
import app.parchment.views.notes.CreateNote
import app.parchment.views.notes.NoteDetail
import app.parchment.views.offline.NewOfflineMap
import app.parchment.views.offline.OfflineMaps
import app.parchment.views.place.Place
import app.parchment.views.quickedit.QuickEditElement
import app.parchment.views.quickedit.QuickEditNew
import app.parchment.views.search.Search
import app.parchment.views.settings.SettingsScreen
import app.parchment.views.settings.pages.AccountPage
import app.parchment.views.settings.pages.AppearancePage
import app.parchment.views.settings.pages.AskPage
import app.parchment.views.settings.pages.BehaviorPage
import app.parchment.views.settings.pages.ConnectionsPage
import app.parchment.views.settings.pages.DeveloperPage
import app.parchment.views.settings.pages.ImageryStackPage
import app.parchment.views.settings.pages.IntegrationCatalog
import app.parchment.views.settings.pages.NavigationPage
import app.parchment.views.settings.pages.PasskeysPage
import app.parchment.views.settings.pages.PermissionDetail
import app.parchment.views.settings.pages.PermissionsPage
import app.parchment.views.settings.pages.ReportsPage
import app.parchment.views.settings.pages.RoleDetail
import app.parchment.views.settings.pages.RolesPage
import app.parchment.views.settings.pages.SessionsPage
import app.parchment.views.settings.pages.UserDetail
import app.parchment.views.settings.pages.UsersPage
import app.parchment.views.timeline.Timeline
import app.parchment.views.transit.TransitRouteDetail
import app.parchment.views.vehicles.VehicleDetail

/** The view each route renders, like the `component` of each web route record. */
@Composable
fun RouteContent(route: Route) {
    val navigator = LocalAppNavigator.current
    val back = navigator::back
    val granted by LocalAppContainer.current.authStore.permissions.collectAsStateWithLifecycle()
    if (!AdminAccess.allows(route, granted)) return NotFound()
    when (route) {
        Route.Map, Route.Signin, is Route.Street -> Unit
        is Route.Offline -> ViewUnavailable(route)
        is Route.OAuthConsent -> OAuthConsent(route)
        is Route.LinkWatch -> LinkWatch(route)
        is PlaceRoute -> Place(route)
        Route.MyLocation -> MyLocation(route)
        is Route.Directions -> Directions(route)
        is Route.Trip -> TripDetail(route)
        Route.Guidance -> Guidance(route)
        Route.RoutePreview -> RoutePreview(route)
        is Route.SearchResults -> Search(route)
        is Route.Ask -> Ask(route)
        is Route.ConnectOpenRouter -> ConnectOpenRouter(route)
        is Route.Library -> Library(route)
        is Route.LibraryArchive -> Archive(route)
        is Route.LayerEditorNew, is Route.LayerEditor -> LayerEditor(route)
        is Route.CanvasEditor -> CanvasEditor(route)
        is Route.CanvasPublic -> PublicCanvas(route)
        is Route.RoutePublic -> PublicRoute(route)
        is Route.CollectionPublic -> PublicCollection(route)
        is Route.Collection -> Collection(route)
        Route.RouteBuilder, is Route.RouteBuilderEdit -> RouteBuilder(route)
        is Route.RouteDetail -> RouteDetail(route)
        Route.Settings -> SettingsScreen(navigator::navigate, navigator::closeSettings)
        is Route.Account -> AccountPage(route, navigator::navigate, back)
        Route.Sessions -> SessionsPage(back)
        Route.Passkeys -> PasskeysPage(back)
        is Route.Behavior -> BehaviorPage(route, back) { navigator.navigate(Route.Integrations(capability = "locationHistory")) }
        is Route.Appearance -> AppearancePage(route, navigator::navigate, back)
        Route.SatelliteImagery -> ImageryStackPage(navigator::navigate, back)
        Route.Users -> UsersPage(navigator::navigate, back)
        is Route.UserDetail -> UserDetail(route.id, navigator::navigate, back)
        Route.Roles -> RolesPage(navigator::navigate, back)
        is Route.RoleDetail -> RoleDetail(route.id, navigator::navigate, back)
        Route.Permissions -> PermissionsPage(navigator::navigate, back)
        is Route.PermissionDetail -> PermissionDetail(route.id, navigator::navigate, back)
        is Route.NavigationSettings -> NavigationPage(route, back)
        is Route.AskSettings -> AskPage(route, back)
        is Route.Connections -> ConnectionsPage(route, navigator::navigate, back)
        is Route.Integrations -> IntegrationCatalog(IntegrationScope.USER, navigator::navigate, back, route.capability, route.focus)
        Route.SystemIntegrations -> IntegrationCatalog(IntegrationScope.SYSTEM, navigator::navigate, back)
        Route.Reports -> ReportsPage(back)
        Route.Developer -> DeveloperPage(back)
        is Route.Note -> NoteDetail(route)
        is Route.NoteCreate -> CreateNote(route)
        is Route.QuickEditNew -> QuickEditNew(route)
        is Route.QuickEditElement -> QuickEditElement(route)
        Route.Lookout -> Lookout(route)
        is Route.FriendDetail -> FriendDetail(route)
        is Route.DeviceDetail -> DeviceDetail(route)
        is Route.TrackerDetail -> VehicleDetail(route)
        is Route.TransitRoute -> TransitRouteDetail(route)
        Route.Dashboard -> Dashboard(route)
        is Route.Timeline -> Timeline(route)
        Route.OfflineMaps -> OfflineMaps(route)
        Route.OfflineMapsNew, is Route.OfflineMapsEdit -> NewOfflineMap(route)
        is Route.NotFound -> NotFound()
    }
}
