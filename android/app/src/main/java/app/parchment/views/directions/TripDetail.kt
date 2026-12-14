package app.parchment.views.directions

import app.parchment.components.ui.baseContainer
import androidx.compose.runtime.setValue
import app.parchment.components.offline.OfflineDataNotice
import app.parchment.components.sheet.SheetHeaderControls
import app.parchment.components.ui.openInAppBrowser
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.parchment.components.directions.AdviceStatusLine
import app.parchment.components.directions.adviceToneColor
import app.parchment.components.directions.rememberNowMs
import app.parchment.components.directions.trip.CONTENT_START
import app.parchment.components.guidance.GuidanceBlockedRow
import app.parchment.components.guidance.GuidanceStartButton
import app.parchment.components.guidance.rememberGuidanceStarter
import app.parchment.components.directions.trip.Fix
import app.parchment.components.directions.trip.RAIL_COLUMN
import app.parchment.components.directions.trip.Tracking
import app.parchment.components.directions.trip.TripLiveSlots
import app.parchment.components.directions.trip.TripTransitState
import app.parchment.components.transit.alerts.ServiceAlerts
import app.parchment.components.transit.departures.DelayText
import app.parchment.components.transit.departures.DepartureBoard
import app.parchment.components.transit.departures.RealtimeMark
import app.parchment.components.transit.departures.TransitAlerts
import app.parchment.components.transit.trip.BoardingHint
import app.parchment.components.transit.trip.StationGuidanceRows
import app.parchment.components.transit.trip.TransitLegLive
import app.parchment.lib.directions.ADVICE_TICK_MS
import app.parchment.lib.directions.AdviceStatus
import app.parchment.lib.directions.AdviceSurface
import app.parchment.lib.directions.AdviceTone
import app.parchment.lib.directions.AdviceWriter
import app.parchment.lib.directions.adviceReach
import app.parchment.lib.directions.formatClockCompact
import app.parchment.lib.directions.tightChanges
import app.parchment.lib.transit.BOARD_REFRESH_MS
import app.parchment.lib.transit.BoardLeg
import app.parchment.lib.transit.GuidanceSegment
import app.parchment.lib.transit.isCurrentDeparture
import app.parchment.lib.transit.stationTransfer
import app.parchment.lib.transit.stationWalksAt
import app.parchment.lib.transit.waitWalkSeconds
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import android.content.Intent
import android.text.format.DateFormat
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.directions.DURATION_UNIT_KEYS
import app.parchment.components.directions.FrameTrip
import app.parchment.components.directions.trip.TripColorBySelect
import app.parchment.components.directions.trip.TripColorLegend
import app.parchment.components.directions.trip.TripStop
import app.parchment.components.directions.trip.TripStrip
import app.parchment.components.directions.trip.TripTimelineUi
import app.parchment.components.directions.trip.placeStopDisplay
import app.parchment.components.directions.trip.rememberTripWaypoints
import app.parchment.components.directions.trip.tripTimeline
import app.parchment.components.ui.LucideIcon
import app.parchment.components.directions.tripContainer
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.directions.RouteProfileType
import app.parchment.lib.directions.TimelineEntry
import app.parchment.lib.directions.WaypointRole
import app.parchment.lib.directions.canColorBy
import app.parchment.lib.directions.formatClock
import app.parchment.lib.directions.formatCost
import app.parchment.lib.directions.legDetail
import app.parchment.lib.directions.parseSavedTripBody
import app.parchment.lib.directions.waypointLabel
import app.parchment.lib.directions.savedTripKey
import app.parchment.lib.directions.signatureSegments
import app.parchment.lib.directions.snapshotRequest
import app.parchment.lib.directions.stripSegments
import app.parchment.lib.directions.timelineLegs
import app.parchment.lib.directions.toJson
import app.parchment.lib.directions.tripOptionFromJson
import app.parchment.lib.directions.tripProfiles
import app.parchment.lib.directions.tripSignature
import app.parchment.lib.directions.tripTimelineEntries
import app.parchment.lib.directions.tripTitle
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.place.placeToDisplay
import app.parchment.lib.router.RoutePath
import app.parchment.lib.time.formatDurationParts
import app.parchment.lib.units.formatDistance
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.components.transit.vehicles.TripVehicles
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.TripOption
import app.parchment.views.map.LocalSheetPeek
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject

private const val LIBRARY_WRITE = "library:write"
private const val PREMIUM_NAVIGATION = "premium:navigation"
private const val SAVED_TRIPS_WAIT_MS = 10_000L
private const val SAVED_TRIPS_RETRY_MS = 300L

/**
 * The web's `TripDetail.vue` as planned (14b): finds the trip from the list, a `pt` snapshot, a saved trip (`st`) or a
 * re-plan matching `sig`; pins the hero over the strip and the timeline; and colours the map by the profile picked or the
 * cycling leg opened. Live transit is 14c's; Start and Preview are 14e's.
 */
@Composable
fun TripDetail(route: Route.Trip) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvas = LocalMapCanvasState.current
    val reportPeek = LocalSheetPeek.current
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val t = rememberTranslate()
    val store = container.directionsStore
    val savedTrips = container.savedTripsStore
    val state by store.state.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val saved by savedTrips.trips.collectAsStateWithLifecycle()
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val unitSystem by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = unitSystem == UnitSystem.Metric
    val use24Hour = DateFormat.is24HourFormat(context)
    val canSave = LIBRARY_WRITE in permissions

    // A link's planning inputs plan the list behind the page, which a `sig` re-plan matches against.
    LaunchedEffect(Unit) {
        if (route.query.wp.isNotEmpty() && route.query != store.query()) store.applyQuery(route.query)
    }
    LaunchedEffect(canSave) { if (canSave) savedTrips.refresh() }

    // The page writes `pt` onto its own route once the share link is ready; only the token it opened with is recovered.
    val openedPt = remember(route.st) { route.pt }
    var stored by remember(route.st) { mutableStateOf<TripOption?>(null) }
    var recovering by remember(route.st) { mutableStateOf(false) }
    var checked by remember(route.st) { mutableStateOf(false) }
    val list = state.trips?.trips
    val trip = list?.firstOrNull { it.id == route.id }
        ?: state.openedTrip?.takeIf { it.id == route.id }
        ?: stored
        ?: route.sig?.takeIf { checked && !recovering }?.let { sig -> list?.firstOrNull { tripSignature(it.signatureSegments()) == sig } }

    // A saved trip, then the snapshot, when the list in memory doesn't hold this trip.
    LaunchedEffect(route.st, openedPt) {
        if (store.state.value.trips?.trips?.any { it.id == route.id } != true && (openedPt != null || route.st != null)) {
            recovering = true
            try {
                route.st?.let { id ->
                    // The account's library may still be opening when a link lands here.
                    withTimeoutOrNull(SAVED_TRIPS_WAIT_MS) {
                        while (!savedTrips.loaded.value) {
                            savedTrips.refresh()
                            if (!savedTrips.loaded.value) delay(SAVED_TRIPS_RETRY_MS)
                        }
                    }
                    stored = savedTrips.get(id)?.body?.trip?.let(::tripOptionFromJson)
                }
                if (stored == null && openedPt != null) {
                    stored = store.openSnapshot(openedPt)?.also { store.rememberSnapshot(route.query, tripSignature(it.signatureSegments()), it, openedPt) }
                }
            } finally {
                recovering = false
            }
        }
        checked = true
    }

    LaunchedEffect(trip) {
        val current = trip ?: return@LaunchedEffect
        if (current === stored) store.showOpenedTrip(current) else store.selectTrip(current.id)
        // Keeps the route's id the trip's own after a signature match, without a history entry.
        val top = navigator.current as? Route.Trip
        if (current.id != route.id && top != null && top.id == route.id) navigator.replace(top.copy(id = current.id))
    }
    // The list moved on: back to Directions, once recovery and planning have settled.
    LaunchedEffect(trip == null, state.loading, state.trips, recovering, checked) {
        val s = store.state.value
        if (checked && trip == null && !recovering && !s.loading && s.trips != null) navigator.replace(Route.Directions(route.query))
    }

    FrameTrip(trip?.id, trip = { trip }, stops = { store.state.value.filledStops.mapNotNull { it.point } })

    // Live transit (14c): boards every 30 s and advice every 10 s while the page is in the foreground.
    val transit = remember {
        TripTransitState(
            container.transitDeparturesService,
            container.transitAlertsStore,
            location = { lastKnownLocation(context)?.let { Fix(Coordinates(it.latitude, it.longitude), it.accuracy.toDouble().takeIf { _ -> it.hasAccuracy() }) } },
            onChange = { moved ->
                store.replaceTrip(moved)
                if (stored?.id == moved.id) stored = moved
            },
        )
    }
    val now = rememberNowMs()
    val clock = remember(use24Hour) { { at: java.time.Instant -> formatClockCompact(at, use24Hour) } }
    val writer = remember(t, clock) { AdviceWriter(t, clock) }
    val currentTrip by rememberUpdatedState(trip)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(trip?.id) {
        val opened = currentTrip ?: return@LaunchedEffect
        if (opened.segments.none { it.mode == "transit" }) return@LaunchedEffect
        transit.reset(opened)
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            launch {
                while (true) {
                    currentTrip?.let { transit.load(it, store.advicePrefs, System.currentTimeMillis().toDouble()) }
                    delay(BOARD_REFRESH_MS)
                }
            }
            while (true) {
                delay(ADVICE_TICK_MS)
                currentTrip?.let { current ->
                    val start = current.segments.firstOrNull()?.geometry?.firstOrNull()
                    transit.tick(current, store.advicePrefs, System.currentTimeMillis().toDouble(), start, t, clock)
                }
            }
        }
    }
    val advice = trip?.let { transit.advice(it, store.advicePrefs, now) }
    val adviceStatus = advice?.let { writer.status(it, now, AdviceSurface.Header) }
    val tracking = trip?.let { transit.tracking(it, advice) }

    // Colour by: the trip-wide choice wins on the legs it covers; an open cycling leg shows comfort on its own.
    var colorBy by remember { mutableStateOf<RouteProfileType?>(null) }
    val openLegs = remember(trip?.id) { mutableStateListOf<Int>() }
    val strip = remember(trip) { trip?.stripSegments().orEmpty() }
    LaunchedEffect(trip?.id) {
        if (colorBy != null && colorBy !in tripProfiles(strip)) colorBy = null
    }
    LaunchedEffect(trip?.id, colorBy, openLegs.toList()) {
        canvas.tripProfiles = strip.indices.mapNotNull { i ->
            val profile = colorBy?.takeIf { canColorBy(strip[i], it) }
                ?: RouteProfileType.Stress.takeIf { i in openLegs && (strip[i].mode == "cycling" || strip[i].mode == "biking") && strip[i].edgeSegments.isNotEmpty() }
            profile?.let { i to it }
        }.toMap()
    }
    DisposableEffect(Unit) {
        onDispose {
            canvas.tripProfiles = emptyMap()
            canvas.highlightedInstruction = null
            store.showOpenedTrip(null)
        }
    }

    // Share and save: the request is this trip's planning inputs, signed with the itinerary shown.
    val sig = trip?.let { tripSignature(it.signatureSegments()) }
    val request = remember(route.query, sig) { sig?.let { JsonObject(snapshotRequest(route.query, it)) } }
    val key = remember(request, trip) { if (trip != null && request != null) savedTripKey(request, trip.signatureSegments(), trip.startTime.toString()) else null }
    val savedTrip = remember(saved, key) { key?.let { k -> saved.firstOrNull { it.body?.let(::savedTripKey) == k } } }
    val title = savedTrip?.name?.ifEmpty { null } ?: request?.let { tripTitle(it, t) }.orEmpty()
    var link by remember { mutableStateOf<Pair<String, String>?>(null) }
    var saving by remember { mutableStateOf(false) }

    suspend fun linkFor(trip: TripOption, sig: String, key: String): String? {
        val pt = store.snapshot(route.query, sig, trip) ?: return null
        val url = ServerPreset.webOriginFor(server) + RoutePath.format(Route.Trip(trip.id, route.query, sig, pt))
        val top = navigator.current as? Route.Trip
        if (top != null && top.id == trip.id && top.pt != pt) navigator.replace(top.copy(pt = pt))
        link = key to url
        return url
    }
    // The link is ready before the tap, so the share sheet opens at once.
    LaunchedEffect(key) {
        if (trip != null && sig != null && key != null && link?.first != key) linkFor(trip, sig, key)
    }
    fun share() {
        val current = trip ?: return
        scope.launch {
            val url = link?.takeIf { it.first == key }?.second ?: linkFor(current, sig!!, key!!)
            if (url == null) {
                container.historyStore.error(t("directions.tripPage.shareFailed"))
                return@launch
            }
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, url)
                putExtra(Intent.EXTRA_TITLE, title)
            }
            context.startActivity(Intent.createChooser(send, title))
        }
    }
    fun toggleSaved() {
        val current = trip ?: return
        if (saving) return
        saving = true
        scope.launch {
            try {
                val existing = savedTrip
                if (existing != null) savedTrips.delete(existing.id)
                else parseSavedTripBody(buildBody(request!!, current))?.let { savedTrips.save(title, it) }
            } finally {
                saving = false
            }
        }
    }

    val listState = rememberLazyListState()
    val stuck by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0 } }
    var heroHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(heroHeight) {
        if (heroHeight > 0) reportPeek(route, with(density) { heroHeight.toDp() })
    }

    val stops = rememberTripWaypoints(state.trips?.waypoints, trip?.startTime, trip?.endTime)
    val palette by container.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val dark = LocalDarkTheme.current

    val liveSlots = trip?.let { rememberTripLiveSlots(it, transit, advice, now, store.advicePrefs, clock, scope) }
    val guidanceStarter = rememberGuidanceStarter()
    TripVehicles(trip?.segments, canvas)
    LazyColumn(Modifier.fillMaxSize().tripContainer(route.id), state = listState) {
        when {
            trip != null -> {
                stickyHeader(key = "hero") {
                    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.baseContainer).onSizeChanged { heroHeight = it.height }) {
                        Hero(trip, use24Hour, metric, canSave, savedTrip != null, saving, onShare = ::share, onSave = ::toggleSaved) {
                            LiveStatus(adviceStatus, tracking, transit.switchedNote)
                        }
                        GuidanceStartButton(trip, guidanceStarter, Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                        GuidanceBlockedRow(guidanceStarter, Modifier.padding(start = 16.dp, end = 8.dp, bottom = 8.dp))
                        HorizontalDivider(color = if (stuck) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.baseContainer)
                    }
                }
                if (state.plannedOffline) item(key = "offline-notice") {
                    OfflineDataNotice(t("offlineMaps.notice.directions", emptyMap()), Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
                }
                state.onwardLeg?.let { leg ->
                    item(key = "onward") {
                        OnwardLeg(
                            place = state.filledStops.getOrNull(leg + 1)?.let(::waypointLabel).orEmpty(),
                            onPlan = {
                                store.setActiveLeg(leg)
                                navigator.back()
                            },
                        )
                    }
                }
                tripBody(
                    trip = trip,
                    strip = strip,
                    stops = stops,
                    colorBy = colorBy,
                    onColorBy = { colorBy = it },
                    dark = dark,
                    ui = TripTimelineUi(
                        openLegs = openLegs.toSet(),
                        onOpenLeg = { i, open -> if (open) openLegs.add(i) else openLegs.remove(i) },
                        highlighted = canvas.highlightedInstruction,
                        onHighlight = { canvas.highlightedInstruction = it },
                        premium = PREMIUM_NAVIGATION in permissions,
                        metric = metric,
                        distance = { formatDistance(it, metric) },
                        clock = { formatClock(it, use24Hour) },
                        placeDisplay = { stop -> placeStopDisplay(stop) { place -> placeToDisplay(place, t, { palette.colorFor(it, dark) }, use24Hour) } },
                        onUnlock = { href -> runCatching { uriHandler.openUri(href) } },
                        live = liveSlots,
                    ),
                    t = t,
                )
            }
            recovering || state.loading || !checked -> {
                item(key = "controls") { ControlsRow() }
                item(key = "loading") { TripSkeleton() }
            }
            else -> {
                item(key = "controls") { ControlsRow() }
                item(key = "gone") { Gone(onPlanAgain = { navigator.replace(Route.Directions(route.query)) }) }
            }
        }
        item(key = "bottom") { Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars)) }
    }
}

/** `{ request, trip }` as a saved trip seals it. */
private fun buildBody(request: JsonObject, trip: TripOption) = kotlinx.serialization.json.buildJsonObject {
    put("request", request)
    put("trip", trip.toJson())
}

/** The strip, then the timeline. */
private fun LazyListScope.tripBody(
    trip: TripOption,
    strip: List<app.parchment.lib.directions.StripSegment>,
    stops: List<TripStop>,
    colorBy: RouteProfileType?,
    onColorBy: (RouteProfileType?) -> Unit,
    dark: Boolean,
    ui: TripTimelineUi,
    t: app.parchment.lib.i18n.Translate,
) {
    item(key = "strip") {
        TripStrip(
            trip,
            strip,
            stops,
            colorBy,
            dark,
            Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp),
            header = { TripColorLegend(strip, colorBy, Modifier.padding(bottom = 12.dp)) },
            labels = { TripColorBySelect(strip, colorBy, onColorBy) },
        )
    }
    item(key = "timeline-gap") { Spacer(Modifier.height(20.dp)) }
    val details = trip.segments.map(::legDetail)
    val last = trip.segments.lastOrNull()
    val lastEnd = last?.let { details.last().end }
    val entries: List<TimelineEntry<TripStop>> = tripTimelineEntries(
        trip.timelineLegs(),
        stops,
        origin = { stubStop("origin", WaypointRole.Origin, t("directions.leg.start"), trip.segments.firstOrNull()?.startTime ?: trip.startTime) },
        destination = { stubStop("destination", WaypointRole.Destination, lastEnd?.label ?: t("directions.leg.destination"), last?.endTime ?: trip.endTime) },
        stopLabel = t("directions.waypointName.stop"),
    )
    tripTimeline(trip, entries, details, t, ui)
}

/** An end the request didn't name: a hollow ring for the origin, a pin for the destination. */
private fun stubStop(id: String, role: WaypointRole, title: String, time: java.time.Instant) =
    TripStop(id, role, title, time, "MapPin", "lucide", null, ownIcon = false, detail = null)

/**
 * How long the trip takes and when it gets there, pinned while the timeline scrolls; Share and Save on the right.
 * M3: [Icon buttons](https://m3.material.io/components/icon-buttons/overview).
 */
@Composable
private fun Hero(
    trip: TripOption,
    use24Hour: Boolean,
    metric: Boolean,
    canSave: Boolean,
    saved: Boolean,
    saving: Boolean,
    onShare: () -> Unit,
    onSave: () -> Unit,
    live: @Composable () -> Unit = {},
) {
    val t = rememberTranslate()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 8.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                val display = MaterialTheme.typography.displaySmall
                Text(
                    buildAnnotatedString {
                        formatDurationParts(trip.totalDuration).forEachIndexed { i, part ->
                            if (i > 0) append(" ")
                            append(part.value.toString())
                            withStyle(SpanStyle(fontSize = 22.sp, color = muted)) { append(" " + t(DURATION_UNIT_KEYS.getValue(part.unit))) }
                        }
                    },
                    style = display.copy(fontSize = 36.sp, lineHeight = 40.sp, fontFeatureSettings = "tnum"),
                    maxLines = 1,
                )
                Spacer(Modifier.width(8.dp))
                Text(formatDistance(trip.totalDistance, metric), style = MaterialTheme.typography.bodyMedium, color = muted, modifier = Modifier.padding(bottom = 4.dp))
            }
            Text(
                listOfNotNull("${formatClock(trip.startTime, use24Hour)} – ${formatClock(trip.endTime, use24Hour)}", trip.cost?.let(::formatCost)).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = muted,
                modifier = Modifier.padding(top = 2.dp),
            )
            live()
        }
        IconButton(onClick = onShare) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = t("general.share"))
        }
        if (canSave) IconToggleButton(
            checked = saved,
            onCheckedChange = { onSave() },
            enabled = !saving,
            modifier = Modifier.semantics { stateDescription = t(if (saved) "general.unsave" else "general.save") },
        ) {
            Icon(
                painterResource(if (saved) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark),
                contentDescription = t(if (saved) "general.unsave" else "general.save"),
            )
        }
        SheetHeaderControls()
    }
}

/** Back and close for the states with no hero. */
@Composable
private fun ControlsRow() {
    Row(Modifier.fillMaxWidth().padding(end = 4.dp), horizontalArrangement = Arrangement.End) { SheetHeaderControls() }
}

/** While the trip is recovered or planned: a duration block, two lines, then three rows of a circle and two lines. */
@Composable
private fun TripSkeleton() {
    val shade = MaterialTheme.colorScheme.surfaceContainerHighest
    @Composable
    fun Bar(width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier) =
        Box(modifier.width(width).height(height).background(shade, RoundedCornerShape(6.dp)))
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Bar(80.dp, 36.dp)
            Bar(48.dp, 16.dp)
        }
        Bar(112.dp, 16.dp, Modifier.padding(top = 8.dp))
        Bar(192.dp, 16.dp, Modifier.padding(top = 8.dp))
        Column(Modifier.padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            repeat(3) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(28.dp).background(shade, CircleShape))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Bar(120.dp, 14.dp)
                        Bar(180.dp, 12.dp)
                    }
                }
            }
        }
    }
}

/** Nothing matches and nothing is loading: the trip has gone, and Plan again re-plans the same search. */
@Composable
private fun Gone(onPlanAgain: () -> Unit) {
    val t = rememberTranslate()
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(t("directions.tripPage.gone"), style = MaterialTheme.typography.titleSmall)
        Text(t("directions.tripPage.goneBody"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(onClick = onPlanAgain, modifier = Modifier.padding(top = 8.dp)) {
            LucideIcon("RefreshCw", 16.dp)
            Spacer(Modifier.width(8.dp))
            Text(t("directions.tripPage.planAgain"))
        }
    }
}

/** The advice under the hero's times, where the boarded run's times come from, and why the trip moved runs. */
@Composable
private fun LiveStatus(status: AdviceStatus?, tracking: Tracking?, switched: String?) {
    val t = rememberTranslate()
    if (status == null && switched == null) return
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        status?.let {
            val suffix = when (tracking) {
                Tracking.Scheduled -> t("directions.advice.status.scheduled")
                Tracking.MayNotRun -> t("directions.advice.status.mayNotRun")
                else -> null
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                AdviceStatusLine(it, Modifier.weight(1f, fill = false))
                suffix?.let { text ->
                    Text(
                        " · $text",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (tracking == Tracking.MayNotRun) adviceToneColor(AdviceTone.Doubt) else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
        switched?.let {
            Row(
                Modifier.background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape).padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LucideIcon("RefreshCw", 14.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** 14c's parts of the timeline: the tight-change note, each ride's board, live time, hint, guidance and alerts. */
@Composable
private fun rememberTripLiveSlots(
    trip: TripOption,
    transit: TripTransitState,
    advice: app.parchment.lib.directions.TripAdvice?,
    now: Double,
    prefs: app.parchment.lib.directions.AdvicePrefs,
    clock: (java.time.Instant) -> String,
    scope: kotlinx.coroutines.CoroutineScope,
): TripLiveSlots {
    val t = rememberTranslate()
    val context = LocalContext.current
    val guidance = remember(trip) { trip.segments.map(GuidanceSegment::of) }
    val tight = remember(trip) { tightChanges(trip.segments) }
    val instant = java.time.Instant.ofEpochMilli(now.toLong())
    val reach = advice?.let { adviceReach(it.state) }
    fun hasGuidance(i: Int) = stationTransfer(guidance, i) != null || stationWalksAt(guidance, i).isNotEmpty() || guidance[i].stationEntrance != null
    return TripLiveSlots(
        aboveRide = { i ->
            tight[i]?.let {
                Text(
                    t("directions.advice.tightChangeHere", mapOf("minutes" to it.minutes.toString())),
                    style = MaterialTheme.typography.labelLarge,
                    color = adviceToneColor(AdviceTone.Hurry),
                    modifier = Modifier.padding(start = 16.dp + RAIL_COLUMN, bottom = 6.dp),
                )
            }
        },
        ride = { i ->
            val segment = trip.segments[i]
            val runs = transit.board(i)
            val current = runs.firstOrNull { isCurrentDeparture(segment, it.ms) }
            val alerts = transit.legAlertsAt(i, instant)
            val position = guidance[i].boardingPosition
            TransitLegLive(
                getOn = current?.takeIf { it.realTime }?.let { run ->
                    {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            RealtimeMark()
                            run.delaySec?.let { DelayText(it.toInt()) }
                        }
                    }
                },
                board = if (runs.size > 1) {
                    {
                        DepartureBoard(
                            transit.chips(trip, i, prefs, now, reach, t, clock),
                            BoardLeg.of(segment),
                            transit.rebooking,
                            onChoose = { ms -> scope.launch { transit.pick(trip, i, ms) } },
                            contentPadding = PaddingValues(start = CONTENT_START, end = 14.dp),
                        )
                    }
                } else null,
                footer = if (position != null || hasGuidance(i) || alerts.isNotEmpty()) {
                    {
                        Column(Modifier.padding(start = CONTENT_START, end = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            position?.let { BoardingHint(it, segment.lineColor, current?.let { run -> waitWalkSeconds(it, run.ms, now) }) }
                            if (hasGuidance(i)) StationGuidanceRows(guidance, i)
                            if (alerts.isNotEmpty()) ServiceAlerts(TransitAlerts(alerts, instant), instant, null, { url -> openInAppBrowser(context, url) })
                        }
                    }
                } else null,
                feedAlerts = transit.alerts[i].orEmpty().isNotEmpty(),
            )
        },
        walkGuidance = { i -> if (trip.segments[i].mode == "walking" && hasGuidance(i)) ({ StationGuidanceRows(guidance, i) }) else null },
    )
}

/** The leg after this trip still waits for a time (`useOnwardLeg`): where it goes, and Plan it. */
@Composable
private fun OnwardLeg(place: String, onPlan: () -> Unit) {
    val t = rememberTranslate()
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(t("directions.legs.next", mapOf("place" to place)), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                Text(t("directions.legs.whenReady"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.FilledTonalButton(onClick = onPlan) { Text(t("directions.legs.planNext")) }
        }
    }
}
