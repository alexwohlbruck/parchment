package app.parchment.views.place

import app.parchment.R
import app.parchment.components.command.ContextualCommands
import app.parchment.components.ui.shareLink
import app.parchment.lib.command.Command
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.placeWebsites
import app.parchment.lib.shortcuts.ShortcutAction
import app.parchment.lib.search.getSearchResultName
import app.parchment.components.ui.copyText
import app.parchment.components.ui.openInAppBrowser
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.parchment.components.place.LocalPlaceTransition
import app.parchment.components.place.placeContainer
import android.location.Location
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.MapSelection
import app.parchment.components.place.PlacePanel
import app.parchment.components.place.PlacePanelActions
import app.parchment.components.place.details.DetailHandlers
import app.parchment.components.place.header.editableElement
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.place.PLACE_FIT_DURATION_MS
import app.parchment.lib.place.PLACE_FIT_MAX_ZOOM
import app.parchment.lib.place.createGeometryGeoJSON
import app.parchment.lib.place.fitsBounds
import app.parchment.lib.place.hasOutline
import app.parchment.lib.place.placeZoom
import app.parchment.lib.router.RoutePath
import app.parchment.services.system.lastKnownLocation
import app.parchment.stores.UnitSystem
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.PlaceRoute
import app.parchment.router.Route
import app.parchment.lib.place.getPlaceRoute
import app.parchment.types.Place
import app.parchment.types.Coordinates
import app.parchment.types.SelectedMode
import app.parchment.components.directions.longDuration
import app.parchment.components.place.header.PlaceTravelTime
import app.parchment.lib.directions.MODE_ICONS
import app.parchment.lib.directions.TravelTime
import kotlinx.coroutines.delay
import app.parchment.types.PlaceGeometry
import app.parchment.views.map.LocalSheetPeek
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos

/**
 * Every place route, like the web's `Place.vue`: loads the place, pins and outlines it on the map, frames
 * it above the sheet, and shows the panel.
 */
@Composable
fun Place(route: PlaceRoute) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvas = LocalMapCanvasState.current
    val reportPeek = LocalSheetPeek.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val store = container.placeStore
    val state by store.state.collectAsStateWithLifecycle()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val directions = container.directionsStore

    // The query (`?tab=`) changes without reloading the place.
    val key = route.placeKey
    LaunchedEffect(key) {
        container.categoryPaletteStore.refresh()
        store.open(key)
    }
    val current = state.takeIf { it.route == key }
    val place = current?.place

    LaunchedEffect(key, place) {
        if (current != null) canvas.selection = place?.let { selectionFor(key, it) }
    }
    // `showPlace`: once the place has loaded, unless the view has already moved on.
    LaunchedEffect(key, place, current?.loading) {
        if (place == null || current?.loading != false) return@LaunchedEffect
        container.accountScope.current.first { it != null }
        container.recentsStore.recordPlace(place)
    }
    val geometry = place?.geometry?.value
    DisposableEffect(key, geometry) {
        if (geometry != null) canvas.returnToSelection = { framePlace(canvas, geometry) }
        onDispose {
            if (canvas.selection?.owner == key) {
                canvas.selection = null
                canvas.returnToSelection = null
            }
        }
    }
    LaunchedEffect(key, current?.frame) {
        val geometry = place?.geometry?.value ?: return@LaunchedEffect
        snapshotFlow { canvas.framingReady }.first { it }
        // Lets the map take the settled padding first: setting padding cancels a camera animation.
        repeat(2) { withFrameNanos {} }
        framePlace(canvas, geometry)
    }

    val actions = remember(route, place, server) {
        val center = place?.geometry?.value?.center
        val osm = editableElement(place?.externalIds?.get("osm"))
        val presetId = place?.icon?.presetId
        PlacePanelActions(
            onDirections = {
                if (place != null && center != null) directions.directionsTo(place, center)
                navigator.navigate(Route.Directions(directions.query()))
            },
            onPlanRoute = {
                if (place != null && center != null) directions.directionsFrom(place, center)
                navigator.navigate(Route.Directions(directions.query()))
            },
            onEdit = osm?.let { (type, id) -> { navigator.navigate(Route.QuickEditElement(type, id)) } },
            onCategory = presetId?.let {
                {
                    navigator.navigate(
                        Route.SearchResults(categoryId = it, categoryName = place.placeType?.value, categoryIconCategory = place.icon?.category),
                    )
                }
            },
            onChip = { chip -> chip.searchId?.let { navigator.navigate(Route.SearchResults(categoryId = it, categoryName = chip.label)) } },
            onRetry = { store.open(route, retry = true) },
            shareUrl = ServerPreset.webOriginFor(server) + RoutePath.format(route),
            details = DetailHandlers(
                openUrl = { url -> openInAppBrowser(context, url) },
                openLink = { uri -> runCatching { uriHandler.openUri(uri) } },
                copy = { text, message -> copyText(context, text, message) },
            ),
            onSelectTab = { tab -> navigator.replace(route.withQuery(route.query.copy(tab = tab.takeIf { it != "overview" }))) },
            onOpenPlace = { related ->
                store.seed(related)
                navigator.navigate(getPlaceRoute(related.id))
            },
            onBrand = { brand ->
                navigator.navigate(
                    Route.SearchResults(brandKey = brand.brandKey, brandName = brand.name, lat = center?.lat?.toString(), lng = center?.lng?.toString()),
                )
            },
            onNearby = { category ->
                navigator.navigate(Route.SearchResults(categoryId = category.presetId, categoryName = category.name, categoryIconCategory = category.iconCategory))
            },
            onOpenRoute = navigator::navigate,
        )
    }

    PlaceCommands(place.takeIf { current?.loading == false }, actions)

    CompositionLocalProvider(LocalPlaceTransition provides key) {
    PlacePanel(
        modifier = Modifier.placeContainer(key),
        travelTime = placeTravelTime(place?.geometry?.value?.center),
        place = place,
        loading = current?.loading ?: true,
        failure = current?.failure,
        shownOffline = current?.shownOffline == true,
        distanceMetres = place?.geometry?.value?.center?.let { center -> lastKnownLocation(context)?.distanceTo(center.lat, center.lng) },
        metric = unitSystem == UnitSystem.Metric,
        tab = route.query.tab,
        complex = route.query.complex,
        actions = actions,
        onPeek = { reportPeek(route, it) },
    )
    }
}

/**
 * The stored mode's time from the user to [destination] for the Directions button (`usePlaceTravelTime`), sharing the
 * mode buttons' cache. Null without premium, without a fix, or until it's known.
 */
@Composable
private fun placeTravelTime(destination: Coordinates?): PlaceTravelTime? {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val store = container.directionsStore
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val times by store.travelTimes.collectAsStateWithLifecycle()
    val state by store.state.collectAsStateWithLifecycle()
    val from = remember(destination) { lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) } }
    if (PREMIUM_NAVIGATION !in permissions || from == null || destination == null) return null
    LaunchedEffect(from, destination, state.selectedMode) {
        delay(ESTIMATE_DEBOUNCE_MS)
        store.estimatePlace(from, destination)
    }
    val (mode, time) = store.placeTravelTime(times, from, destination)
    val ready = time as? TravelTime.Ready ?: return null
    return PlaceTravelTime(MODE_ICONS[mode].takeIf { mode != SelectedMode.MULTI }, longDuration(ready.seconds))
}

private const val PREMIUM_NAVIGATION = "premium:navigation"
private const val ESTIMATE_DEBOUNCE_MS = 400L

private fun selectionFor(route: Route, place: Place): MapSelection? {
    val geometry = place.geometry?.value ?: return null
    val outline = if (hasOutline(place)) createGeometryGeoJSON(place).toString() else null
    return MapSelection(route, geometry.center, outline, getSearchResultName(place))
}

/** Fits an area or line with bounds; flies to anything else. */
private fun framePlace(canvas: MapCanvasState, geometry: PlaceGeometry) {
    val bounds = geometry.bounds
    if (bounds != null && fitsBounds(geometry.type, hasBounds = true)) {
        canvas.fitVisible(bounds, PLACE_FIT_MAX_ZOOM, PLACE_FIT_DURATION_MS)
    } else {
        canvas.flyTo(geometry.center, placeZoom(geometry.type))
    }
}

private fun Location.distanceTo(lat: Double, lng: Double): Double {
    val result = FloatArray(1)
    Location.distanceBetween(latitude, longitude, lat, lng, result)
    return result[0].toDouble()
}

/** The web's place commands in the palette, under the place's name: Ctrl+D runs its Directions here. */
@Composable
private fun PlaceCommands(place: app.parchment.types.Place?, actions: PlacePanelActions) {
    val t = rememberTranslate()
    val context = LocalContext.current
    val commands = remember(place, actions, t) {
        if (place == null) return@remember emptyList()
        fun command(key: String, icon: Int, description: String? = null, run: () -> Unit) = Command(
            id = "place.$key",
            name = t("palette.commands.place.$key.name"),
            icon = icon,
            description = description ?: t("palette.commands.place.$key.description").takeIf { !it.startsWith("palette.") },
            keywords = t("palette.commands.place.$key.keywords").takeIf { !it.startsWith("palette.") },
            shortcut = if (key == "directions") ShortcutAction.Directions else null,
        ) { run() }
        val phone = place.contactInfo.phone?.value
        val website = placeWebsites(place).firstOrNull()
        val title = place.name?.value ?: place.placeType?.value.orEmpty()
        listOfNotNull(
            place.geometry?.let { command("directions", R.drawable.ic_directions, run = actions.onDirections) },
            place.geometry?.let { command("directionsFrom", R.drawable.ic_route, run = actions.onPlanRoute) },
            phone?.let { command("call", R.drawable.ic_call, it) { actions.details.openLink("tel:$it") } },
            website?.let { command("website", R.drawable.ic_public, it) { actions.details.openUrl(it) } },
            command("share", R.drawable.ic_share) { shareLink(context, actions.shareUrl, title) },
            actions.onEdit?.let { command("edit", R.drawable.ic_edit, run = it) },
        )
    }
    ContextualCommands(place?.name?.value, commands)
}
