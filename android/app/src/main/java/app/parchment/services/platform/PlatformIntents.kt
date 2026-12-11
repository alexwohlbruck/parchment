package app.parchment.services.platform

import android.content.Context
import android.content.Intent
import app.parchment.AppContainer
import app.parchment.MainActivity
import app.parchment.lib.links.LinkTarget
import app.parchment.lib.links.parchmentLinkRoute
import app.parchment.lib.links.geoTarget
import app.parchment.lib.links.isMapLink
import app.parchment.lib.links.mapLinkTarget
import app.parchment.lib.links.SelectionTarget
import app.parchment.lib.links.selectionTarget
import app.parchment.lib.platform.SnapshotPlace
import kotlinx.coroutines.launch
import app.parchment.router.Route
import app.parchment.types.AttributedValue
import app.parchment.types.Coordinates
import app.parchment.types.Place

/**
 * The ways in from outside the app's screens (23d–23f): widgets, shortcuts, the Quick Settings tile and the share
 * sheet all open [MainActivity] with one of these, which [handle] turns into a route.
 */
object PlatformIntents {
    private const val ACTION_DIRECTIONS = "app.parchment.action.DIRECTIONS_TO"
    private const val ACTION_SEARCH = "app.parchment.action.SEARCH"
    private const val ACTION_DIRECTIONS_HOME = "app.parchment.action.DIRECTIONS_HOME"
    private const val EXTRA_PLACE_ID = "place-id"
    private const val EXTRA_LABEL = "label"
    private const val EXTRA_LAT = "lat"
    private const val EXTRA_LNG = "lng"
    private const val EXTRA_QUERY = "query"

    private fun activity(context: Context, action: String) =
        Intent(context, MainActivity::class.java).setAction(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun directionsTo(context: Context, place: SnapshotPlace): Intent = activity(context, ACTION_DIRECTIONS)
        .putExtra(EXTRA_PLACE_ID, place.id)
        .putExtra(EXTRA_LABEL, place.label)
        .putExtra(EXTRA_LAT, place.lat)
        .putExtra(EXTRA_LNG, place.lng)

    /** Directions to whatever Home is when it's used, so a shortcut made before Home was set still works. */
    fun directionsHome(context: Context): Intent = activity(context, ACTION_DIRECTIONS_HOME)

    fun search(context: Context): Intent = activity(context, ACTION_SEARCH)

    /** Text selected in another app: searched for, or opened when it's a link. */
    fun searchSelection(context: Context, text: String): Intent = search(context).putExtra(EXTRA_QUERY, text)

    fun openPath(context: Context, path: String): Intent =
        activity(context, Intent.ACTION_VIEW).putExtra(MainActivity.EXTRA_OPEN_PATH, path)

    /** Directions with nothing filled in. */
    fun directions(context: Context): Intent = openPath(context, "/directions")

    /** Opens what [intent] asks for; false when it isn't one of ours. */
    fun handle(context: Context, intent: Intent, container: AppContainer): Boolean {
        when (intent.action) {
            ACTION_SEARCH -> when (val target = selectionTarget(intent.getStringExtra(EXTRA_QUERY))) {
                is SelectionTarget.Link -> if (!openLink(target.url, container)) container.incomingRoute.value = Route.SearchResults(query = target.url)
                is SelectionTarget.Search -> container.incomingRoute.value = Route.SearchResults(query = target.query)
                null -> {
                    container.incomingRoute.value = Route.Map
                    container.searchRequested.value = true
                }
            }
            ACTION_DIRECTIONS_HOME -> container.platformSnapshot.snapshot.value.home
                ?.let { openDirections(container, it.id, it.label, it.lat, it.lng) }
                ?: run { container.incomingRoute.value = Route.Directions() }
            ACTION_DIRECTIONS -> openDirections(
                container,
                intent.getStringExtra(EXTRA_PLACE_ID)?.also { PlatformShortcuts.reportUsed(context, it) } ?: return false,
                intent.getStringExtra(EXTRA_LABEL).orEmpty(),
                intent.getDoubleExtra(EXTRA_LAT, Double.NaN).takeIf { it.isFinite() } ?: return false,
                intent.getDoubleExtra(EXTRA_LNG, Double.NaN).takeIf { it.isFinite() } ?: return false,
            )
            else -> return false
        }
        return true
    }

    /**
     * A link from another app (23f, 23j): a `geo:` URI, a Google or Apple Maps link (read by the server), or a
     * `parchment://` link or one of Parchment's own pages. False when it's none of these; one that names nothing says so.
     */
    fun openLink(url: String, container: AppContainer): Boolean {
        val unsupported = { container.historyStore.error(container.strings.t("platform.links.unsupported")) }
        when {
            url.startsWith("geo:", ignoreCase = true) -> geoTarget(url)?.let { open(container, it) } ?: unsupported()
            isMapLink(url) -> container.scope.launch {
                container.mapLinks.resolve(url)?.let(::mapLinkTarget)?.let { open(container, it) } ?: unsupported()
            }
            else -> parchmentLinkRoute(url, container.serverStore.selected.value)?.let { openRoute(container, it) } ?: return false
        }
        return true
    }

    /** A link to a page this build doesn't have opens the map and says so, as Maps apps do. */
    private fun openRoute(container: AppContainer, route: Route) {
        if (route is Route.NotFound) {
            container.incomingRoute.value = Route.Map
            container.historyStore.show(container.strings.t("platform.links.notFound"))
        } else {
            container.incomingRoute.value = route
        }
    }

    fun open(container: AppContainer, target: LinkTarget) = when (target) {
        is LinkTarget.Open -> container.incomingRoute.value = target.route
        is LinkTarget.DirectionsTo -> openDirections(container, "coords/${target.lat}/${target.lng}", target.name.orEmpty(), target.lat, target.lng)
    }

    private fun openDirections(container: AppContainer, id: String, label: String, lat: Double, lng: Double) {
        val place = Place(id = id, name = AttributedValue(label, "parchment"))
        container.directionsStore.directionsTo(place, Coordinates(lat, lng))
        container.incomingRoute.value = Route.Directions(container.directionsStore.query())
    }
}
