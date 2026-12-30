package app.parchment.views.directions

import app.parchment.components.ui.baseContainer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.services.contacts.PickContactAddress
import app.parchment.services.contacts.readContactAddress
import app.parchment.components.ui.PoliteAnnouncement
import app.parchment.components.offline.OfflineDataNotice

import android.text.format.DateFormat
import app.parchment.components.directions.LegRow
import app.parchment.components.directions.DestinationArrivals
import app.parchment.components.directions.destinationArrivals
import app.parchment.lib.directions.arrivalTarget
import app.parchment.lib.directions.offersArrivalPoints
import app.parchment.types.Place
import app.parchment.components.directions.StopTimeSheet
import app.parchment.components.directions.StopTimeTarget
import app.parchment.components.directions.WaypointActions
import app.parchment.components.directions.preferences.RoutingPreferencesSheet
import app.parchment.lib.directions.ClockStyle
import app.parchment.lib.directions.ConstraintSummary
import app.parchment.lib.directions.LegStatus
import app.parchment.lib.directions.StopWindow
import app.parchment.lib.directions.constraintSummary
import app.parchment.lib.directions.legHandoffTimes
import app.parchment.lib.directions.stopWindows
import app.parchment.lib.directions.waypointLabel
import app.parchment.lib.directions.waypointRole
import app.parchment.lib.i18n.Translate
import app.parchment.types.WaypointTimeConstraint
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.mutableLongStateOf
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.parchment.components.directions.CrossoverTip
import app.parchment.components.directions.rememberNowMs
import app.parchment.lib.directions.ADVICE_TICK_MS
import app.parchment.lib.directions.AdviceStatus
import app.parchment.lib.directions.AdviceSurface
import app.parchment.lib.directions.AdviceWriter
import app.parchment.lib.directions.MISSED_REPLAN_GAP_MS
import app.parchment.lib.directions.crossover
import app.parchment.lib.directions.formatClockCompact
import app.parchment.lib.directions.listAdvice
import app.parchment.lib.directions.missedTrips
import app.parchment.lib.directions.replanIntervalMs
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import app.parchment.components.directions.FrameTrip
import app.parchment.components.directions.ModeToggles
import app.parchment.components.directions.TimeAxis
import app.parchment.components.directions.TimelineLayout
import app.parchment.components.directions.TripListRow
import app.parchment.components.directions.TripScheduleRow
import app.parchment.components.directions.TripTimeSheet
import app.parchment.components.directions.WaypointInput
import app.parchment.components.directions.WaypointSummary
import app.parchment.components.directions.WaypointSuggestions
import app.parchment.components.directions.rememberTimelineLayout
import app.parchment.components.directions.tripSections
import app.parchment.components.directions.waypointSuggestions
import app.parchment.components.sheet.SheetHeaderControls
import app.parchment.components.ui.EmptyState
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.currentLocationWaypoint
import app.parchment.lib.directions.getTimezoneWarning
import app.parchment.lib.directions.isCurrentLocation
import app.parchment.components.guidance.FreeRoamButton
import app.parchment.components.guidance.GuidanceBlockedRow
import app.parchment.components.guidance.GuidanceStarter
import app.parchment.components.guidance.rememberGuidanceStarter
import app.parchment.lib.guidance.FreeMode
import app.parchment.lib.guidance.freeRoamMode
import app.parchment.lib.directions.tripSignature
import app.parchment.lib.directions.signatureSegments
import app.parchment.lib.i18n.rememberTranslate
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
import app.parchment.views.map.LocalSheetFull
import app.parchment.views.map.LocalSheetPeek
import app.parchment.views.map.LocalSheetRaise
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val PREMIUM_NAVIGATION = "premium:navigation"
private const val SUGGEST_DEBOUNCE_MS = 150L
private const val ESTIMATE_DEBOUNCE_MS = 400L

/** Only the top few big places get their points listed; past that the list is noise. */
private const val MAX_ARRIVAL_PARENTS = 2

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
    var stopTimeIndex by remember { mutableStateOf<Int?>(null) }
    var preferencesOpen by remember { mutableStateOf(false) }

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
    val contactPicker = rememberLauncherForActivityResult(PickContactAddress()) { uri ->
        val index = editing ?: return@rememberLauncherForActivityResult
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val contact = readContactAddress(context, uri) ?: return@launch
            val center = canvas.center() ?: return@launch
            val found = runCatching { container.searchService.autocomplete(contact.address, center).results }.getOrDefault(emptyList())
                .firstOrNull { it.lat != null && it.lng != null }
            if (found == null) {
                container.historyStore.error(t("platform.contacts.notFound", mapOf("name" to contact.name.ifEmpty { contact.address })))
                return@launch
            }
            val named = if (contact.name.isEmpty()) found else found.copy(title = contact.name, description = contact.address)
            store.setStop(index, Waypoint(Coordinates(named.lat!!, named.lng!!), autocompleteResultToPlace(named)))
            focus.clearFocus()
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

    var pointsByResult by remember { mutableStateOf<Map<String, List<Place>>>(emptyMap()) }
    var expandedPoints by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(suggestions.results, state.selectedMode) {
        val mode = state.selectedMode
        suggestions.results.filter { offersArrivalPoints(it, mode) }.take(MAX_ARRIVAL_PARENTS).forEach { result ->
            val key = "$mode:${result.id}"
            if (key in pointsByResult) return@forEach
            runCatching { container.arrivalPointsService.fetch(result.id, mode) }.onSuccess { pointsByResult = pointsByResult + (key to it.places) }
        }
    }
    val destinationIndex = state.waypoints.indexOfLast { it.point != null }.takeIf { it > 0 }
    val destinationTarget = destinationIndex?.let { arrivalTarget(state.waypoints[it]) }
    var destinationArrivals by remember { mutableStateOf<DestinationArrivals?>(null) }
    LaunchedEffect(destinationTarget, state.selectedMode) {
        destinationArrivals = destinationTarget?.let { target ->
            runCatching { container.arrivalPointsService.fetch(target, state.selectedMode) }.getOrNull()
                ?.let { DestinationArrivals(it.parent, it.places, state.waypoints[destinationIndex].place?.id) }
        }
    }
    fun pickPlace(index: Int, place: Place) {
        store.setStop(index, Waypoint(place.geometry?.value?.center ?: return, place))
        focus.clearFocus()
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
    val use24Hour = DateFormat.is24HourFormat(context)
    val now = rememberNowMs()
    val advice = remember(trips, now, state.departureTime) { trips?.trips?.let { listAdvice(it, store.advicePrefs, now) }.orEmpty() }
    val writer = remember(t, use24Hour) { AdviceWriter(t) { formatClockCompact(it, use24Hour) } }
    val statuses = remember(advice, writer) { advice.mapValues { (_, a) -> writer.status(a, now, AdviceSurface.Card) } }
    val tip = remember(trips, now, writer) { trips?.trips?.let { crossover(it, now) }?.let { writer.crossover(it) to it.iconMode } }
    KeepLeaveNowFresh(store, state)
    PoliteAnnouncement(trips?.trips?.takeIf { !state.loading && it.isNotEmpty() }?.size?.let { t.plural("directions.tripCount", it, mapOf("n" to "$it")) })
    val showAxis = editing == null && view == TripView.Timeline && !state.loading && layout != null && !trips?.trips.isNullOrEmpty()

    fun openTrip(listed: TripOption) {
        if (state.legs != null && store.chooseTrip(listed.id)) return
        val trip = if (state.legs != null) store.state.value.journey ?: listed else listed
        store.selectTrip(listed.id)
        val sig = tripSignature(trip.signatureSegments())
        val tripRoute = Route.Trip(trip.id, query, sig)
        navigator.navigate(tripRoute)
        scope.launch {
            val pt = store.snapshot(query, sig, trip) ?: return@launch
            if (navigator.current == tripRoute) navigator.replace(tripRoute.copy(pt = pt))
        }
    }

    val raiseSheet = LocalSheetRaise.current
    val folded = !LocalSheetFull.current && editing == null && state.waypoints.size == 2 && state.waypoints.all { it.point != null }
    LaunchedEffect(editing) { if (editing != null) raiseSheet() }

    val stops = rememberStopTimes(store, state, use24Hour, t)
    val starter = rememberGuidanceStarter()
    val freeRoam = remember(state.waypoints, state.selectedMode) { freeRoamMode(state.waypoints, state.selectedMode) }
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
            Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.baseContainer)) {
                Column(Modifier.onSizeChanged { controlsHeight = it.height }.padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (folded) WaypointSummary(state.waypoints, onExpand = raiseSheet, onSwap = store::swapStops)
                    else WaypointInput(
                        waypoints = state.waypoints,
                        editing = editing,
                        summaries = stops.summaries,
                        legs = stops.legs,
                        actions = WaypointActions(
                            onEdit = { index ->
                                editing = index
                                typed = ""
                            },
                            onQuery = { typed = it },
                            onCurrentLocation = ::fillCurrentLocation,
                            onClear = store::clearStop,
                            onSwap = store::swapStops,
                            onMove = store::moveStopOrder,
                            onTime = { stopTimeIndex = it },
                            onLeg = store::setActiveLeg,
                            onAddStop = {
                                store.addStop()
                                editing = store.state.value.waypoints.lastIndex
                                typed = ""
                            },
                        ),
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
                        onPreferences = { preferencesOpen = true },
                    )
                }
                if (showAxis) TimeAxis(layout!!, pan)
            }
        }
        val arrivals = destinationArrivals?.takeIf { editing == destinationIndex && typed.isEmpty() && (it.parent != null || it.points.isNotEmpty()) }
        if (editing != null && arrivals != null) {
            destinationArrivals(arrivals, "destination" in expandedPoints, { expandedPoints = expandedPoints + "destination" }) { pickPlace(editing!!, it) }
        } else if (editing != null) {
            waypointSuggestions(
                suggestions,
                onCurrentLocation = { fillCurrentLocation(editing!!) },
                onPick = { result ->
                    val index = editing ?: return@waypointSuggestions
                    store.setStop(index, Waypoint(Coordinates(result.lat!!, result.lng!!), autocompleteResultToPlace(result)))
                    focus.clearFocus()
                },
                pointsFor = { id -> pointsByResult["${state.selectedMode}:$id"].orEmpty() },
                expanded = expandedPoints,
                onExpand = { expandedPoints = expandedPoints + it },
                onPickPoint = { place -> editing?.let { pickPlace(it, place) } },
                onContact = { contactPicker.launch(Unit) }.takeIf { typed.isBlank() },
            )
        } else {
            val waiting = state.legs?.let { board -> board.plans.getOrNull(board.activeLeg)?.takeIf { it.status == LegStatus.Waiting }?.let { board.activeLeg } }
            if (waiting != null) item(key = "waiting") {
                LegWaiting(
                    place = state.filledStops.getOrNull(waiting)?.let(::waypointLabel).orEmpty(),
                    canLeaveNow = state.legs?.plans?.getOrNull(waiting - 1)?.pick?.endTime?.let { !it.isAfter(Instant.now()) } ?: true,
                    onLeaveNow = { store.leaveNow(waiting) },
                    onSetTime = { stopTimeIndex = state.waypoints.indexOf(state.filledStops[waiting]) },
                )
            } else results(state, store::plan, layout, pan, view, grouped, statuses, tip, ::openTrip, freeRoam, starter)
        }
        item(key = "bottom") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
    }

    stopTimeIndex?.let { index ->
        StopTimeSheet(
            target = stops.target(index, state),
            onApply = { constraint ->
                store.setStopTime(index, constraint)
                stopTimeIndex = null
            },
            onDismiss = { stopTimeIndex = null },
        )
    }
    if (preferencesOpen) RoutingPreferencesSheet(state.selectedMode, onDismiss = { preferencesOpen = false })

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
    statuses: Map<String, AdviceStatus?>,
    tip: Pair<String, String>?,
    onOpen: (TripOption) -> Unit,
    freeRoam: FreeMode?,
    starter: GuidanceStarter,
) {
    val destination = state.waypoints.lastOrNull()?.place?.timezone
    val warning = destination?.let { getTimezoneWarning(ZoneId.systemDefault().id, it) }
    if (warning != null) item(key = "timezone") { TimezoneNotice(warning.offsetDifferenceText) }
    val trips = state.trips
    when {
        state.loading -> item(key = "loading") {
            Box(Modifier.fillParentMaxHeight(0.55f).fillMaxWidth(), contentAlignment = Alignment.Center) { DirectionsLoading() }
        }
        trips != null && trips.trips.isNotEmpty() -> {
            if (state.plannedOffline) item(key = "offline-notice") {
                OfflineDataNotice(rememberTranslate()("offlineMaps.notice.directions", emptyMap()), Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            tip?.let { (text, mode) -> item(key = "crossover") { CrossoverTip(text, mode, Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) } }
            tripSections(trips.trips, grouped, planned = trips) { trip, hideType ->
                if (view == TripView.Timeline && layout != null) TripScheduleRow(trip, layout, pan, hideType, onOpen = { onOpen(trip) }, advice = statuses[trip.id])
                else TripListRow(trip, hideType, onOpen = { onOpen(trip) }, advice = statuses[trip.id])
            }
        }
        trips != null && state.tripsFilteredOut -> item(key = "no-trips") { Notice("directions.noTrips") }
        freeRoam != null -> item(key = "free-roam") {
            Column(Modifier.fillParentMaxHeight(0.3f).fillMaxWidth(), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                FreeRoamButton(freeRoam, onClick = { starter.roam(freeRoam) })
                GuidanceBlockedRow(starter, Modifier.padding(horizontal = 16.dp))
            }
        }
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

/** Frames the drawn trip and the stops above the sheet once a plan lands. */
@Composable
private fun FrameTrips(store: DirectionsStore) {
    val state by store.state.collectAsStateWithLifecycle()
    FrameTrip(state.plannedAt, trip = { store.state.value.chosenTrip }, stops = { store.state.value.filledStops.mapNotNull { it.point } })
}

/**
 * `useTripListAdvice`'s freshness, for a leave-now list while the app is in the foreground: drops missed trips and
 * re-plans at once (no more than every 10 s), else re-plans quietly every 20 s while a row asks to act, 60 s otherwise.
 */
@Composable
private fun KeepLeaveNowFresh(store: DirectionsStore, state: DirectionsState) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val trips = state.trips?.trips
    var lastMissedReplan by remember { mutableLongStateOf(0L) }
    LaunchedEffect(trips, state.departureTime, state.plannedAt) {
        if (state.departureTime != null || trips.isNullOrEmpty()) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                val now = System.currentTimeMillis()
                val advice = listAdvice(trips, store.advicePrefs, now.toDouble())
                val missed = missedTrips(advice, trips.size)
                if (missed.isNotEmpty() && now - lastMissedReplan >= MISSED_REPLAN_GAP_MS) {
                    lastMissedReplan = now
                    store.removeTrips(missed)
                    store.refresh()
                    return@repeatOnLifecycle
                }
                if (now - state.plannedAt >= replanIntervalMs(advice, trips, now.toDouble())) {
                    store.refresh()
                    return@repeatOnLifecycle
                }
                delay(ADVICE_TICK_MS)
            }
        }
    }
}

/** Each stop's time badge and window, and the leg rows under the stops, for the fields and the time sheet. */
private class StopTimes(
    val summaries: List<ConstraintSummary?>,
    val legs: Map<Int, LegRow>,
    private val constraints: List<WaypointTimeConstraint?>,
    private val windows: List<StopWindow>,
    private val arrivals: Map<Int, Instant>,
) {
    fun target(index: Int, state: DirectionsState) = StopTimeTarget(
        index = index,
        role = waypointRole(index, state.waypoints.size),
        label = state.waypoints.getOrNull(index)?.let(::waypointLabel),
        constraint = constraints.getOrNull(index),
        previous = constraints.getOrNull(index - 1),
        next = constraints.getOrNull(index + 1),
        arrivesAt = arrivals[index],
        earliest = windows.getOrNull(index)?.earliest,
        latest = windows.getOrNull(index)?.latest,
    )
}

@Composable
private fun rememberStopTimes(store: DirectionsStore, state: DirectionsState, use24Hour: Boolean, t: Translate): StopTimes =
    remember(state.waypoints, state.departureTime, state.legs, state.trips, state.selectedTripId, use24Hour) {
        val constraints = store.stopConstraints(state)
        val journey = state.journey
        val arrivals = legHandoffTimes(journey)
        val style = ClockStyle(use24Hour)
        val board = state.legs
        val legs = board?.plans?.mapIndexed { i, plan ->
            val times = plan.pick?.let { "${style.clock(it.startTime)} – ${style.clock(it.endTime)}" }
            (i + 1) to LegRow(i, plan, active = i == board.activeLeg, times = times)
        }?.toMap().orEmpty()
        val summaries = state.waypoints.mapIndexed { i, wp ->
            if (wp.point == null) null else constraintSummary(constraints[i], arrivals[i].takeIf { i !in legs }, t, style = style)
        }
        StopTimes(summaries, legs, constraints, stopWindows(journey, constraints), arrivals)
    }

/** The active leg waits for the rider to say when they leave: Leaving now once they can be there, or a time. */
@Composable
private fun LegWaiting(place: String, canLeaveNow: Boolean, onLeaveNow: () -> Unit, onSetTime: () -> Unit) {
    val t = rememberTranslate()
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(t("directions.legs.waitingTitle", mapOf("place" to place)), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            t("directions.legs.waitingBody"),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (canLeaveNow) Button(onClick = onLeaveNow) { Text(t("directions.legs.leaveNow")) }
            FilledTonalButton(onClick = onSetTime) {
                LucideIcon("Clock", 18.dp)
                Spacer(Modifier.width(8.dp))
                Text(t("directions.legs.setTime"))
            }
        }
    }
}
