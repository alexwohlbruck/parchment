package app.parchment.lib.layout

import app.parchment.router.LibraryKind
import app.parchment.router.Route

/**
 * How the device is driven, as Material's adaptive guidance reads a desktop: a mouse or trackpad ([finePointer]), a PC
 * ([pc], `FEATURE_PC`), ChromeOS ([chromeOs]), or a desktop window: one with a caption bar, or floating free of the display's edges ([desktopWindow]).
 */
data class InputEnvironment(
    val finePointer: Boolean = false,
    val pc: Boolean = false,
    val chromeOs: Boolean = false,
    val desktopWindow: Boolean = false,
) {
    /** An expanded window with any of these gets the sidebar; touch alone keeps the tablet's floating card. */
    val desktop: Boolean get() = finePointer || pc || chromeOs || desktopWindow

    companion object {
        /** A debug launch's override: `desktop` forces the sidebar, `touch` keeps the card even with a mouse. */
        fun forced(shell: String?): InputEnvironment? = when (shell) {
            "desktop" -> InputEnvironment(pc = true)
            "touch" -> InputEnvironment()
            else -> null
        }
    }
}

/** Material's extra-large window class: from here the navigation starts as the drawer, below it as the rail so the map keeps its room. */
const val SIDEBAR_EXPANDED_MIN_WINDOW_DP = 1600f

fun sidebarExpandedByDefault(windowWidthDp: Float): Boolean = windowWidthDp >= SIDEBAR_EXPANDED_MIN_WINDOW_DP

/** The sidebar's destinations, in the web's `DesktopNavigation` order. Settings sits in the footer. */
enum class SidebarDestination { Search, Dashboard, Directions, Ask, Library, Lookout, Timeline, OfflineMaps, Settings }

/** The destination the open view belongs to, which the sidebar marks as selected; none for a place or a pin. */
fun sidebarDestination(content: List<Route>): SidebarDestination? = when (val top = content.lastOrNull()) {
    null -> SidebarDestination.Dashboard
    is Route.SearchResults -> SidebarDestination.Search
    is Route.Directions, is Route.Trip -> SidebarDestination.Directions
    is Route.Ask, is Route.ConnectOpenRouter -> SidebarDestination.Ask
    is Route.Library, is Route.LibraryArchive, is Route.Collection, is Route.RouteDetail, Route.RouteBuilder,
    is Route.RouteBuilderEdit, is Route.LayerEditor, is Route.LayerEditorNew, is Route.CanvasEditor -> SidebarDestination.Library
    Route.Lookout, is Route.FriendDetail, is Route.DeviceDetail, is Route.TrackerDetail -> SidebarDestination.Lookout
    is Route.Timeline -> SidebarDestination.Timeline
    Route.OfflineMaps, Route.OfflineMapsNew, is Route.OfflineMapsEdit -> SidebarDestination.OfflineMaps
    Route.Dashboard -> SidebarDestination.Dashboard
    else -> null
}

/** The route each destination opens; Search and Dashboard open the panel's own dashboard instead. */
fun sidebarRoute(destination: SidebarDestination, askRoute: Route.Ask): Route? = when (destination) {
    SidebarDestination.Search, SidebarDestination.Dashboard -> null
    SidebarDestination.Directions -> Route.Directions()
    SidebarDestination.Ask -> askRoute
    SidebarDestination.Library -> Route.Library(LibraryKind.Collections)
    SidebarDestination.Lookout -> Route.Lookout
    SidebarDestination.Timeline -> Route.Timeline()
    SidebarDestination.OfflineMaps -> Route.OfflineMaps
    SidebarDestination.Settings -> Route.Settings
}
