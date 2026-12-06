package app.parchment.views.place

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.MapSelection
import app.parchment.components.place.PlacePanel
import app.parchment.components.place.PlacePanelActions
import app.parchment.components.place.details.DetailHandlers
import app.parchment.components.place.header.editableElement
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.map.camera.Rect
import app.parchment.lib.map.camera.calculateFitPadding
import app.parchment.lib.map.camera.Padding
import app.parchment.lib.place.PLACE_FIT_DURATION_MS
import app.parchment.lib.place.PLACE_FIT_MAX_ZOOM
import app.parchment.lib.place.createGeometryGeoJSON
import app.parchment.lib.place.fitsBounds
import app.parchment.lib.place.hasOutline
import app.parchment.lib.place.placeZoom
import app.parchment.lib.router.RoutePath
import app.parchment.stores.UnitSystem
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.PlaceRoute
import app.parchment.router.Route
import app.parchment.lib.place.getPlaceRoute
import app.parchment.types.Place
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
    val density = LocalDensity.current
    val uriHandler = LocalUriHandler.current
    val store = container.placeStore
    val state by store.state.collectAsStateWithLifecycle()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()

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
    val geometry = place?.geometry?.value
    DisposableEffect(key, geometry) {
        if (geometry != null) canvas.returnToSelection = { framePlace(canvas, geometry, density.density) }
        onDispose {
            if (canvas.selection?.owner == key) {
                canvas.selection = null
                canvas.returnToSelection = null
            }
        }
    }
    LaunchedEffect(key, current?.frame) {
        val geometry = place?.geometry?.value ?: return@LaunchedEffect
        snapshotFlow { canvas.contentSheetAtRest && canvas.bottomPadding > 0 }.first { it }
        // Lets the map take the settled padding first: setting padding cancels a camera animation.
        repeat(2) { withFrameNanos {} }
        framePlace(canvas, geometry, density.density)
    }

    val actions = remember(route, place, server) {
        val center = place?.geometry?.value?.center
        val osm = editableElement(place?.externalIds?.get("osm"))
        val presetId = place?.icon?.presetId
        PlacePanelActions(
            onDirections = { navigator.navigate(Route.Directions) },
            onPlanRoute = { navigator.navigate(Route.Directions) },
            onEdit = osm?.let { (type, id) -> { navigator.navigate(Route.QuickEditElement(type, id)) } },
            onCategory = presetId?.let {
                {
                    navigator.navigate(
                        Route.SearchResults(categoryId = it, categoryName = place.placeType?.value, categoryIconCategory = place.icon.category),
                    )
                }
            },
            onChip = { chip -> chip.searchId?.let { navigator.navigate(Route.SearchResults(categoryId = it, categoryName = chip.label)) } },
            onRetry = { store.open(route, retry = true) },
            shareUrl = ServerPreset.webOriginFor(server) + RoutePath.format(route),
            details = DetailHandlers(
                openUrl = { url -> CustomTabsIntent.Builder().build().launchUrl(context, Uri.parse(url)) },
                openLink = { uri -> runCatching { uriHandler.openUri(uri) } },
                copy = { text, message -> copy(context, text, message) },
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
        )
    }

    PlacePanel(
        place = place,
        loading = current?.loading ?: true,
        failure = current?.failure,
        distanceMetres = place?.geometry?.value?.center?.let { center -> lastKnownLocation(context)?.distanceTo(center.lat, center.lng) },
        metric = unitSystem == UnitSystem.Metric,
        tab = route.query.tab,
        complex = route.query.complex,
        actions = actions,
        onPeek = { reportPeek(route, it) },
    )
}

private fun selectionFor(route: Route, place: Place): MapSelection? {
    val geometry = place.geometry?.value ?: return null
    val outline = if (hasOutline(place)) createGeometryGeoJSON(place).toString() else null
    return MapSelection(route, geometry.center, outline)
}

/** Fits an area or line with bounds; flies to anything else. */
private fun framePlace(canvas: MapCanvasState, geometry: PlaceGeometry, density: Float) {
    val bounds = geometry.bounds
    if (bounds != null && fitsBounds(geometry.type, hasBounds = true)) {
        val (width, height) = canvas.size ?: return
        val dp = { px: Double -> px / density }
        val fit = calculateFitPadding(Rect(0.0, 0.0, dp(width), dp(height - canvas.bottomPadding)), dp(width), dp(height))
        val px = Padding(fit.top * density, fit.right * density, fit.bottom * density, fit.left * density)
        canvas.fitBounds(bounds, px, PLACE_FIT_MAX_ZOOM, PLACE_FIT_DURATION_MS)
    } else {
        canvas.flyTo(geometry.center, placeZoom(geometry.type))
    }
}

private fun copy(context: Context, text: String, message: String) {
    val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText(message, text))
    // Android 13 and later show their own confirmation.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

/** The last fix the device already has, without asking for permission. */
private fun lastKnownLocation(context: Context): Location? {
    val granted = listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        .any { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    if (!granted) return null
    val manager = context.getSystemService(LocationManager::class.java) ?: return null
    return try {
        manager.getProviders(true).mapNotNull { manager.getLastKnownLocation(it) }.maxByOrNull { it.time }
    } catch (_: SecurityException) {
        null
    }
}

private fun Location.distanceTo(lat: Double, lng: Double): Double {
    val result = FloatArray(1)
    Location.distanceBetween(latitude, longitude, lat, lng, result)
    return result[0].toDouble()
}
