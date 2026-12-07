package app.parchment.views.directions

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.directions.DirectionsLoading
import app.parchment.components.directions.DirectionsToolbar
import app.parchment.components.directions.ModeToggles
import app.parchment.components.directions.TimeAxis
import app.parchment.components.directions.TimelineLayout
import app.parchment.components.directions.TripListRow
import app.parchment.components.directions.TripScheduleRow
import app.parchment.components.directions.TripTimeSheet
import app.parchment.components.directions.WaypointInput
import app.parchment.components.directions.WaypointSuggestions
import app.parchment.components.directions.rememberTimelineLayout
import app.parchment.components.directions.tripSections
import app.parchment.components.directions.waypointSuggestions
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.components.sheet.SheetHeaderControls
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.currentLocationWaypoint
import app.parchment.lib.directions.boundsFillView
import app.parchment.lib.directions.getTimezoneWarning
import app.parchment.lib.directions.tripsBounds
import app.parchment.lib.directions.isCurrentLocation
import app.parchment.lib.directions.tripSignature
import app.parchment.lib.directions.signatureSegments
import app.parchment.lib.place.poiPartialPlace
import app.parchment.lib.search.autocompleteResultToPlace
import app.parchment.lib.text.isFuzzyMatch
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.services.system.currentLocation
import app.parchment.stores.directions.DirectionsState
import app.parchment.stores.directions.DirectionsStore
import app.parchment.stores.directions.TripView
import app.parchment.types.Coordinates
import app.parchment.types.Waypoint
import app.parchment.types.TripOption
import app.parchment.views.map.LocalSheetPeek
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val PREMIUM_NAVIGATION = "premium:navigation"
private const val SUGGEST_DEBOUNCE_MS = 150L
private const val ESTIMATE_DEBOUNCE_MS = 400L

/**
 * The web's `Directions.vue`: the heading and modes row, then the stop fields and toolbar pinned while the trips scroll
 * beneath them. A link's query fills the stops; every change writes the query back. While open, a map tap fills a stop.
 */
@Composable
fun Directions(route: Route.Directions) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvas = LocalMapCanvasState.current
    val reportPeek = LocalSheetPeek.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val focus = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    val t = rememberTranslate()
    val store = container.directionsStore
    val state by store.state.collectAsStateWithLifecycle()
    val times by store.travelTimes.collectAsStateWithLifecycle()
    val view by store.tripView.collectAsStateWithLifecycle()
    val grouped by store.groupTrips.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val premium = PREMIUM_NAVIGATION in permissions

    LaunchedEffect(Unit) {
        if (route.query.wp.isNotEmpty() && route.query != store.query()) store.applyQuery(route.query) else store.plan()
    }
    // The route's query follows the inputs, replacing itself rather than adding history.
    val query = remember(state.waypoints, state.selectedMode, state.sortOverride, state.departureTime) { store.query() }
    LaunchedEffect(query) {
        val top = navigator.current as? Route.Directions ?: return@LaunchedEffect
        if (top.query != query) navigator.replace(top.copy(query = query))
    }
    DisposableEffect(canvas, store) {
        canvas.onMapTap = { poi, at -> store.fillFromMap(at, poi?.let { poiPartialPlace(it, at, Instant.now().toString()) }) }
        canvas.onStopDragged = store::moveStop
        onDispose {
            canvas.onMapTap = null
            canvas.onStopDragged = null
        }
    }
    FrameTrips(store)

    val travelKey = store.stopsTravelKey(state)
    if (premium) LaunchedEffect(travelKey, state.selectedMode) {
        delay(ESTIMATE_DEBOUNCE_MS)
        store.estimateStops()
    }
    val modeTimes = if (premium) store.modeTimes(times, state) else null

    var editing by remember { mutableStateOf<Int?>(null) }
    var typed by remember { mutableStateOf("") }
    var suggestions by remember { mutableStateOf(WaypointSuggestions(false, emptyList(), loading = false)) }
    var pendingLocation by remember { mutableStateOf<Int?>(null) }
    var timeOpen by remember { mutableStateOf(false) }

    fun fillCurrentLocation(index: Int) {
        val stop = store.currentLocationStop()
        if (stop != null) store.setStop(index, stop) else pendingLocation = index
        focus.clearFocus()
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        val index = pendingLocation ?: return@rememberLauncherForActivityResult
        pendingLocation = null
        if (granted.values.none { it }) return@rememberLauncherForActivityResult
        scope.launch {
            val fix = currentLocation(context) ?: return@launch
            store.setStop(index, currentLocationWaypoint(fix.latitude, fix.longitude, t("directions.currentLocation", emptyMap())))
        }
    }
    LaunchedEffect(pendingLocation) {
        if (pendingLocation != null) permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
    }

    LaunchedEffect(editing, typed) {
        if (editing == null) return@LaunchedEffect
        val locationTitle = t("directions.currentLocation", emptyMap())
        val offerLocation = state.waypoints.none { it.isCurrentLocation } &&
            (typed.isBlank() || isFuzzyMatch(typed, locationTitle) || isFuzzyMatch(typed, t("directions.useCurrentLocation", emptyMap())))
        suggestions = suggestions.copy(currentLocation = offerLocation, loading = true)
        delay(SUGGEST_DEBOUNCE_MS)
        val center = canvas.center() ?: return@LaunchedEffect
        val results = runCatching { container.searchService.autocomplete(typed, center).results }.getOrDefault(emptyList())
        suggestions = WaypointSuggestions(offerLocation, results.filter { it.lat != null && it.lng != null }, loading = false)
    }

    val list = rememberLazyListState()
    val pan = rememberScrollState()
    val sheetWidth = with(density) { LocalWindowInfo.current.containerSize.width.toDp() }
    val trips = state.trips
    val layout = rememberTimelineLayout(trips, sheetWidth)
    var headingHeight by remember { mutableIntStateOf(0) }
    var modesHeight by remember { mutableIntStateOf(0) }
    var controlsHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(headingHeight, modesHeight, controlsHeight) {
        if (controlsHeight > 0) reportPeek(route, with(density) { (headingHeight + modesHeight + controlsHeight).toDp() })
    }
    val showAxis = editing == null && view == TripView.Timeline && !state.loading && layout != null && !trips?.trips.isNullOrEmpty()

    fun openTrip(trip: TripOption) {
        store.selectTrip(trip.id)
        val sig = tripSignature(trip.signatureSegments())
        val tripRoute = Route.Trip(trip.id, query, sig)
        navigator.navigate(tripRoute)
        scope.launch {
            val pt = store.snapshot(query, sig, trip) ?: return@launch
            if (navigator.current == tripRoute) navigator.replace(tripRoute.copy(pt = pt))
        }
    }

    LazyColumn(Modifier.fillMaxSize(), state = list) {
        item(key = "heading") {
            Row(
                Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp).onSizeChanged { headingHeight = it.height },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    t("directions.title", emptyMap()),
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                SheetHeaderControls()
            }
        }
        item(key = "modes") {
            Box(Modifier.onSizeChanged { modesHeight = it.height }.padding(top = 4.dp, bottom = 12.dp)) {
                ModeToggles(state.selection, modeTimes, store::setModeSelection)
            }
        }
        stickyHeader(key = "controls") {
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.onSizeChanged { controlsHeight = it.height }.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WaypointInput(
                        waypoints = state.waypoints,
                        editing = editing,
                        onEdit = { index ->
                            editing = index
                            typed = ""
                        },
                        onQuery = { typed = it },
                        onCurrentLocation = ::fillCurrentLocation,
                        onClear = store::clearStop,
                        onSwap = store::swapStops,
                    )
                    DirectionsToolbar(
                        departureTime = state.departureTime,
                        arriveBy = state.arriveBy,
                        sort = store.effectiveSort,
                        view = view,
                        grouped = grouped,
                        canRefresh = !trips?.trips.isNullOrEmpty(),
                        refreshing = state.refreshing,
                        onWhen = { timeOpen = true },
                        onSort = store::setSort,
                        onView = store::setTripView,
                        onGrouped = store::setGroupTrips,
                        onRefresh = store::refresh,
                    )
                }
                if (showAxis) TimeAxis(layout!!, pan)
            }
        }
        if (editing != null) {
            waypointSuggestions(
                suggestions,
                onCurrentLocation = { fillCurrentLocation(editing!!) },
                onPick = { result ->
                    val index = editing ?: return@waypointSuggestions
                    store.setStop(index, Waypoint(Coordinates(result.lat!!, result.lng!!), autocompleteResultToPlace(result)))
                    focus.clearFocus()
                },
            )
        } else {
            results(state, store::plan, layout, pan, view, grouped, ::openTrip)
        }
        item(key = "bottom") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
    }

    if (timeOpen) TripTimeSheet(
        departureTime = state.departureTime,
        arriveBy = state.arriveBy,
        onApply = { depart, arrive ->
            store.setTime(depart, arrive)
            timeOpen = false
        },
        onDismiss = { timeOpen = false },
    )
}

/** Loading, the trips, or why there are none, under the time-zone notice when the destination keeps another clock. */
private fun LazyListScope.results(
    state: DirectionsState,
    onRetry: () -> Unit,
    layout: TimelineLayout?,
    pan: ScrollState,
    view: TripView,
    grouped: Boolean,
    onOpen: (TripOption) -> Unit,
) {
    val destination = state.waypoints.lastOrNull()?.place?.timezone
    val warning = destination?.let { getTimezoneWarning(ZoneId.systemDefault().id, it) }
    if (warning != null) item(key = "timezone") { TimezoneNotice(warning.offsetDifferenceText) }
    val trips = state.trips
    when {
        state.loading -> item(key = "loading") {
            Box(Modifier.fillParentMaxHeight(0.55f).fillMaxWidth(), contentAlignment = Alignment.Center) { DirectionsLoading() }
        }
        trips != null && trips.trips.isNotEmpty() -> tripSections(trips.trips, grouped, planned = trips) { trip, hideType ->
            if (view == TripView.Timeline && layout != null) TripScheduleRow(trip, layout, pan, hideType, onOpen = { onOpen(trip) })
            else TripListRow(trip, hideType, onOpen = { onOpen(trip) })
        }
        trips != null && state.tripsFilteredOut -> item(key = "no-trips") { Notice("directions.noTrips") }
        state.offline && state.hasFilledStop -> item(key = "offline") {
            val t = rememberTranslate()
            EmptyState(
                title = t("offline.emptyState.title", emptyMap()),
                description = null,
                modifier = Modifier.padding(top = 32.dp),
                action = t("offline.retry", emptyMap()) to onRetry,
            ) { Icon(painterResource(R.drawable.ic_wifi_off), contentDescription = null, modifier = Modifier.size(32.dp)) }
        }
        state.hasFilledStop -> item(key = "no-routes") {
            Box(Modifier.fillParentMaxHeight(0.4f).fillMaxWidth(), contentAlignment = Alignment.Center) { Notice("directions.noRoutes") }
        }
    }
}

@Composable
private fun Notice(key: String) {
    Text(
        rememberTranslate()(key, emptyMap()),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
        textAlign = TextAlign.Center,
    )
}

/** The notice row saying the destination's clock differs from the device's, on the tertiary container. */
@Composable
private fun TimezoneNotice(offset: String) {
    val ink = MaterialTheme.colorScheme.onTertiaryContainer
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LucideIcon("Clock", 16.dp, tint = ink)
        Text(rememberTranslate()("directions.timezoneOffset", mapOf("offset" to offset)), style = MaterialTheme.typography.bodyMedium, color = ink)
    }
}

/**
 * Frames the drawn trip and the stops above the sheet once a plan lands, unless the map already shows them filling half of
 * it (`showTrips`).
 */
@Composable
private fun FrameTrips(store: DirectionsStore) {
    val canvas = LocalMapCanvasState.current
    val state by store.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.plannedAt) {
        val s = store.state.value
        val trip = s.chosenTrip ?: return@LaunchedEffect
        val bounds = tripsBounds(trip.segments.map { it.geometry }, s.filledStops.mapNotNull { it.point }) ?: return@LaunchedEffect
        snapshotFlow { canvas.contentSheetAtRest && canvas.bottomPadding > 0 }.first { it }
        // Lets the map take the settled padding first: setting padding cancels a camera animation.
        repeat(2) { withFrameNanos {} }
        if (!boundsFillView(bounds, canvas.visibleBounds())) canvas.fitVisible(bounds, TRIP_FIT_MAX_ZOOM, TRIP_FIT_DURATION_MS)
    }
}

private const val TRIP_FIT_MAX_ZOOM = 19.0
private const val TRIP_FIT_DURATION_MS = 1_000
