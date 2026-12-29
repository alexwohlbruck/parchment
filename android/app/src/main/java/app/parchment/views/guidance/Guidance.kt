package app.parchment.views.guidance

import app.parchment.components.ui.baseContainer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.material3.BottomSheetDefaults
import app.parchment.components.ui.predictiveBackSheet
import app.parchment.components.ui.rememberPredictiveBack
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.guidance.layouts.GuidanceDashLayout
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.guidance.maneuverLook
import app.parchment.lib.guidance.GuidanceDash
import androidx.compose.foundation.layout.safeDrawing
import app.parchment.components.guidance.LaneGuidanceEffect
import app.parchment.components.transit.vehicles.TripVehicles
import app.parchment.components.guidance.ArrivalPanel
import app.parchment.components.guidance.DestinationSearch
import app.parchment.components.guidance.DockPanel
import app.parchment.components.guidance.DockWatchCard
import app.parchment.components.guidance.panels.GuidanceMenuRow
import app.parchment.components.guidance.FreeRoamMenuRows
import app.parchment.components.guidance.FreeRoamSummary
import app.parchment.lib.guidance.roadText
import app.parchment.components.guidance.GuidanceBanner
import app.parchment.components.guidance.GuidanceAnnouncer
import app.parchment.components.guidance.GuidanceCameraDriver
import app.parchment.components.guidance.GuidanceMapButtons
import app.parchment.components.guidance.GuidanceExtrasMenu
import app.parchment.components.guidance.GuidanceMenu
import app.parchment.components.guidance.ParkingOfferSlot
import app.parchment.components.guidance.panels.AheadSearch
import app.parchment.components.ui.PanelSwitch
import app.parchment.components.guidance.panels.ParkingPanel
import app.parchment.components.guidance.panels.rideParkingDestination
import app.parchment.components.guidance.rememberGuidanceExtras
import app.parchment.components.guidance.GuidanceNoticeChip
import app.parchment.components.guidance.GuidanceSteps
import app.parchment.components.guidance.GuidanceSummary
import app.parchment.components.guidance.GuidanceViewport
import app.parchment.components.guidance.HandoffCard
import app.parchment.components.guidance.RoadNamePill
import app.parchment.components.guidance.HazardChip
import app.parchment.components.guidance.LiveTripTimeline
import app.parchment.components.guidance.transit.TransitApproachPanel
import app.parchment.components.guidance.transit.TransitLead
import app.parchment.components.guidance.transit.TransitOffers
import app.parchment.components.guidance.transit.transitLeads
import app.parchment.lib.guidance.instructions.listedStepText
import app.parchment.lib.guidance.stepText
import app.parchment.lib.guidance.TransitStage
import app.parchment.components.guidance.rememberAlternativeRoutes
import app.parchment.components.guidance.SpeedPanel
import app.parchment.components.guidance.RoutesPanel
import app.parchment.components.guidance.VehiclePickerSheet
import app.parchment.lib.guidance.vehicleChoice
import app.parchment.lib.guidance.withVehicle
import app.parchment.lib.guidance.puckMode
import app.parchment.lib.guidance.modeProfile
import app.parchment.lib.guidance.canReroute
import app.parchment.lib.guidance.upcomingHazard
import app.parchment.components.guidance.bannerContent
import app.parchment.components.guidance.rememberPowerBudget
import app.parchment.components.map.StatusBarScrim
import app.parchment.components.map.coversMapBottom
import app.parchment.lib.directions.formatClock
import app.parchment.lib.guidance.GuidanceCameraState
import app.parchment.lib.guidance.roadLabel
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.units.formatDistance
import app.parchment.router.LocalAppNavigator
import app.parchment.router.LocalMapCanvasState
import app.parchment.router.Route
import app.parchment.stores.UnitSystem
import app.parchment.stores.guidance.GuidanceStatus
import java.time.Instant
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import app.parchment.components.sheet.BottomSheet
import app.parchment.components.sheet.LocalTopBarInset
import app.parchment.components.sheet.SheetDetent
import app.parchment.components.sheet.rememberBottomSheetState
import kotlinx.coroutines.launch

private enum class Panel(val depth: Int) { None(0), Menu(0), Steps(1), Search(1), Parking(1), Routes(1), Docks(1), Destination(1) }

/** The panels that mark places on the map, which leave it most of the window. */
private val MAP_PANELS = setOf(Panel.Search, Panel.Parking, Panel.Docks)

/** Room under the puck for the road-name pill above the sheet. */
private val ROAD_PILL_ROOM = 56.dp

/**
 * The web's `Guidance.vue`. On phones the next turn is at the top, the map with the road name and the map buttons, and
 * a sheet whose peek is the summary and which expands into the menu; on medium and expanded windows the same pieces
 * form the dash (`GuidanceDashLayout`). Leaving doesn't stop guidance.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Guidance(route: Route) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val canvas = LocalMapCanvasState.current
    val context = LocalContext.current
    val density = LocalDensity.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val t = rememberTranslate()
    val store = container.guidanceStore
    val state by store.state.collectAsStateWithLifecycle()
    TripVehicles(state.segments.takeIf { state.roam == null }, canvas)
    LaneGuidanceEffect(store, canvas)
    val transit by store.transit.state.collectAsStateWithLifecycle()
    val prefs by container.navigationPreferencesStore.guidance.collectAsStateWithLifecycle()
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val metric = units == UnitSystem.Metric
    val use24Hour = DateFormat.is24HourFormat(context)
    val budget = rememberPowerBudget()
    val camera = remember { GuidanceCameraState() }
    var following by remember { mutableStateOf(true) }
    var overviewKey by remember { mutableIntStateOf(0) }
    var panel by remember { mutableStateOf(Panel.None) }
    var bannerBottom by remember { mutableFloatStateOf(0f) }
    val dash = LocalLayoutMode.current.wide

    LaunchedEffect(state.isActive) { if (!state.isActive && navigator.current == Route.Guidance) navigator.back() }
    DisposableEffect(view, canvas) {
        view.keepScreenOn = true
        canvas.quietBasemap = true
        onDispose {
            view.keepScreenOn = false
            canvas.quietBasemap = false
        }
    }
    LaunchedEffect(camera) {
        while (true) {
            following = camera.following
            kotlinx.coroutines.delay(250)
        }
    }

    val sheet = rememberBottomSheetState()
    val sheetTop = sheet.top
    val peek = SHEET_PEEK + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val peekPx = with(density) { peek.roundToPx() }
    // The open sheet covers the map without re-padding it, so the camera frames above the peek however far it's pulled.
    val peekTop = (canvas.size?.second?.toFloat() ?: 0f) - peekPx
    var sheetHead by remember { mutableIntStateOf(0) }
    // Deeper panels go back to the menu through PanelSwitch's own gesture.
    val sheetOpen = if (dash) panel != Panel.None else sheet.target == SheetDetent.Full
    val sheetRaised by remember { derivedStateOf { sheet.top < sheet.offsets.peek - 1f } }
    // The phone sheet's own back drops it to its peek; this one closes the dash card's menu.
    val sheetBack = rememberPredictiveBack(dash && panel.depth == 0 && panel != Panel.None) { panel = Panel.None }
    var pickingMarker by remember { mutableStateOf(false) }
    if (pickingMarker) VehiclePickerSheet(
        mode = puckMode(state.travelMode),
        choice = vehicleChoice(prefs.vehicle, state.travelMode),
        onPick = { indicator, color -> container.navigationPreferencesStore.updateGuidance { it.copy(vehicle = withVehicle(it.vehicle, puckMode(state.travelMode), indicator, color)) } },
        onDismiss = { pickingMarker = false },
    )
    fun openPanel(next: Panel) {
        panel = next
        if (!dash) scope.launch { sheet.animateTo(SheetDetent.Full) }
    }
    fun expandSheet() {
        if (dash) panel = Panel.Menu else openPanel(Panel.Menu)
    }
    val docks by container.dockWatch.state.collectAsStateWithLifecycle()
    LaunchedEffect(docks.pickRequested) { if (docks.pickRequested && panel != Panel.Docks) openPanel(Panel.Docks) }
    LaunchedEffect(sheet.detent) {
        if (dash) return@LaunchedEffect
        if (sheet.detent == SheetDetent.Full && panel == Panel.None) panel = Panel.Menu
        if (sheet.detent == SheetDetent.Peek) panel = Panel.None
    }

    fun end() = store.end()

    val directionsState by container.directionsStore.state.collectAsStateWithLifecycle()
    /** On to the next leg of this trip, or else to choosing how to reach the next stop, leaving now. */
    fun continueTrip() {
        if (state.nextLeg != null) return store.startNextLeg()
        val onward = directionsState.onwardLeg ?: return
        store.stop()
        container.directionsStore.leaveNow(onward)
        navigator.replace(Route.Directions())
    }

    val travelMode = state.travelMode
    val alternatives = rememberAlternativeRoutes(store, canvas, container.rerouteService)
    val sound = prefs.soundMode(travelMode)
    val banner = bannerContent(state, metric, t)
    val insets = WindowInsets.safeDrawing
    val canvasHeight = canvas.size?.second?.toFloat() ?: 0f
    val extras = rememberGuidanceExtras(store, canvas, camera) {
        if (dash) insets.getTop(density).toFloat()..canvasHeight
        else bannerBottom..(sheetTop.takeIf { it > bannerBottom } ?: canvas.size?.second?.toFloat() ?: 0f)
    }
    val parkingTarget = if (state.status == GuidanceStatus.Navigating &&
        app.parchment.components.guidance.panels.nearRideEnd(state)) rideParkingDestination(state) else null
    LaunchedEffect(extras.parking, parkingTarget) {
        if (parkingTarget != null) extras.parking.find(parkingTarget)
    }

    fun closePanel() {
        panel = Panel.None
        if (!dash) scope.launch { sheet.animateTo(SheetDetent.Peek) }
    }
    val arrived = state.status == GuidanceStatus.Arrived
    // Once there, the arrival card is all the sheet holds: the trip's options no longer apply.
    LaunchedEffect(arrived) { if (arrived) closePanel() }
    // The open panel carries across the switch between the phone sheet and the dash.
    LaunchedEffect(dash) { if (!dash && panel != Panel.None) sheet.animateTo(SheetDetent.Full) }
    DisposableEffect(dash) {
        if (!dash) canvas.guidanceStartPadding = 0
        onDispose { canvas.guidanceStartPadding = 0 }
    }

    if (state.isActive) GuidanceCameraDriver(
        store, canvas, camera, prefs.cameraMode, prefs.bearingMode, budget,
        if (dash) GuidanceViewport(insets.getTop(density).toFloat(), canvasHeight - insets.getBottom(density) - with(density) { ROAD_PILL_ROOM.toPx() }, density.density)
        else GuidanceViewport(bannerBottom, (peekTop.takeIf { it > bannerBottom } ?: canvas.size?.second?.toFloat() ?: 0f) - with(density) { ROAD_PILL_ROOM.toPx() }, density.density),
        overviewKey, arrived = arrived,
        vehicle = { container.navigationPreferencesStore.guidance.value.vehicle },
    )

    val sheetBody: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth().then(if (dash) Modifier else Modifier.coversMapBottom(canvas, cap = peekPx))) {
            val progress = state.progress
            val roam = state.roam
            Column(Modifier.fillMaxWidth().onSizeChanged { sheetHead = it.height }) {
            BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
            when {
                arrived -> ArrivalPanel(
                    destination = state.destinationLabel,
                    arrivedAt = formatClock(Instant.now(), use24Hour),
                    hasNext = state.nextLeg != null || directionsState.onwardLeg != null,
                    onContinue = ::continueTrip,
                    onDone = ::end,
                    keepGoing = state.keepGoing?.let { t("guidance.free.keepGoing.${it.id}") },
                    onKeepGoing = { state.keepGoing?.let(store::startRoam) },
                )
                roam != null -> FreeRoamSummary(
                    roam = roam,
                    waiting = progress == null,
                    metric = metric,
                    onWhereTo = { openPanel(Panel.Destination) },
                    onEnd = ::end,
                    onExpand = ::expandSheet,
                )
                progress != null -> GuidanceSummary(
                    remainingSeconds = progress.summary.remainingSeconds,
                    arrival = formatClock(Instant.now().plusSeconds(progress.summary.remainingSeconds.toLong()), use24Hour),
                    distance = formatDistance(progress.summary.remainingMeters, metric),
                    onEnd = ::end,
                    onExpand = ::expandSheet,
                )
                else -> Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp), contentAlignment = Alignment.CenterEnd) {
                    FilledTonalButton(onClick = ::end) { Text(t("guidance.exitShort")) }
                }
            }
            }
            // The open sheet stops short of the banner, as on the web; past that its panel scrolls.
            val roomPx = (canvas.size?.second ?: 0).toFloat() - bannerBottom - sheetHead
            val room = with(density) { roomPx.toDp() } - SHEET_TOP_GAP - WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() -
                (if (dash) GuidanceDash.INSET.dp else 0.dp)
            if (!arrived && (sheetOpen || panel != Panel.None || (!dash && sheetRaised))) PanelSwitch(panel, Panel::depth, onBack = { panel = Panel.Menu }.takeIf { panel.depth > 0 }) { shown -> when (shown) {
                Panel.Search -> AheadSearch(store, travelMode, metric, extras::frame, extras::release, onBack = { panel = Panel.Menu }, onDone = ::closePanel)
                Panel.Parking -> ParkingPanel(extras.parking, rideParkingDestination(state), extras::frame, extras::release, onBack = { panel = Panel.Menu }, onDone = ::closePanel)
                Panel.Destination -> DestinationSearch(store, onBack = { panel = Panel.Menu }, onDone = ::closePanel)
                Panel.Docks -> DockPanel(container.dockWatch, onBack = { panel = Panel.Menu }, onDone = ::closePanel)
                Panel.Routes -> RoutesPanel(alternatives, onBack = { panel = Panel.Menu })
                Panel.Steps -> GuidanceSteps(
                    steps = state.route?.steps?.drop((progress?.summary?.stepIndex ?: -1) + 1).orEmpty(),
                    look = { step -> state.route?.let { maneuverLook(it, step) } ?: ManeuverLook(step.kind) },
                    distance = { step -> formatDistance((step.startDistance - (progress?.puck?.s ?: 0.0)).coerceAtLeast(0.0), metric) },
                    text = { step -> state.route?.let { listedStepText(it, step, state.richGuidance, t) } ?: stepText(step.instruction, t) },
                    maxHeight = room.coerceAtLeast(160.dp),
                    onBack = { panel = Panel.Menu },
                )
                else -> Column(Modifier.heightIn(max = room.coerceAtLeast(160.dp)).verticalScroll(rememberScrollState())) {
                    if (shown == Panel.Menu || shown == Panel.None) LiveTripTimeline(store, state, metric, Modifier.padding(top = 8.dp, bottom = 16.dp))
                    GuidanceMenu(
                    cameraMode = prefs.cameraMode,
                    bearingMode = prefs.bearingMode,
                    sound = sound,
                    marker = vehicleChoice(prefs.vehicle, travelMode),
                    onRoutes = { panel = Panel.Routes }.takeIf { canReroute(travelMode) },
                    onSteps = { panel = Panel.Steps },
                    showSteps = state.roam == null,
                    onMarker = { pickingMarker = true },
                    onCameraMode = { mode -> container.navigationPreferencesStore.updateGuidance { it.copy(cameraMode = mode) } },
                    onBearingMode = { mode -> container.navigationPreferencesStore.updateGuidance { it.copy(bearingMode = mode) } },
                    onSound = { mode -> container.navigationPreferencesStore.updateGuidance { it.withSoundMode(travelMode, mode) } },
                    speedDisplay = prefs.speedDisplay.takeIf { modeProfile(travelMode).speedometer },
                    onSpeedDisplay = { display -> container.navigationPreferencesStore.updateGuidance { it.copy(speedDisplay = display) } },
                    extraRows = {
                        if (roam != null) FreeRoamMenuRows(
                            mode = roam.mode,
                            onDestination = { panel = Panel.Destination },
                            onAlongTheWay = { panel = Panel.Search },
                            onMode = store.roaming::setMode,
                        ) else {
                            if (docks.watched != null) GuidanceMenuRow("Bike", t("guidance.menu.docks")) { panel = Panel.Docks }
                            GuidanceExtrasMenu(state, extras.parking, onSearch = { panel = Panel.Search }, onParking = { panel = Panel.Parking })
                        }
                    },
                )
                }
            } }
            if (!dash) Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }

    val bannerStack: @Composable () -> Unit = {
            val stage = state.transit
            val roaming = state.roam != null && state.progress != null && !state.locationOff
            if (transitLeads(state, transit)) TransitLead()
            else if (!roaming) GuidanceBanner(banner, action = if (state.status == GuidanceStatus.Away) {
                {
                    FilledTonalButton(onClick = {
                        val trip = state.trip ?: return@FilledTonalButton
                        val leg = state.legIndex
                        store.stop()
                        container.routePreviewStore.open(trip, leg)
                        navigator.replace(Route.RoutePreview)
                    }) { Text(t("guidance.preview.previewRoute")) }
                }
            } else null)
            state.handoff?.let { HandoffCard(it, onGo = store::settleHandoff) }
            if (docks.watched != null && !arrived && panel != Panel.Docks) DockWatchCard(
                docks,
                onAccept = { scope.launch { container.dockWatch.accept() } },
                onDismiss = container.dockWatch::dismiss,
            )
            if (stage is TransitStage.ToStop) TransitApproachPanel()
            val hazard = state.route?.let { r -> state.progress?.puck?.takeIf { it.snapped }?.let { upcomingHazard(r, it.s, it.speed) } }
            if (state.signalLost) GuidanceNoticeChip(t("guidance.signalLost"), "SatelliteDish")
            else if (hazard != null && state.status == GuidanceStatus.Navigating) HazardChip(hazard, metric)
            TransitOffers(alternatives)
            ParkingOfferSlot(extras, state, hidden = alternatives.offer != null || transit.itinerary != null || panel == Panel.Parking) {
                openPanel(Panel.Parking)
            }
            if (state.backgroundUnavailable) GuidanceNoticeChip(t("guidance.background.unavailable"), "Info")
            if (state.batterySaverNotice) GuidanceNoticeChip(t("guidance.background.batterySaver"), "BatteryLow")
    }

    val speedPanel: @Composable (Modifier, Boolean) -> Unit = { modifier, large -> state.progress?.let { progress ->
        val measuredSpeed by store.measuredSpeed.collectAsStateWithLifecycle()
        SpeedPanel(
            speedMps = if (travelMode == "driving") measuredSpeed else progress.puck.speed,
            limitKmh = progress.summary.speedLimitKmh,
            travelMode = travelMode,
            display = prefs.speedDisplay,
            metric = metric,
            modifier = modifier,
            dash = large,
        )
        } }

    val mapButtons: @Composable (Modifier, Boolean) -> Unit = { modifier, large -> GuidanceMapButtons(
        sound = sound,
        following = following,
        cameraMode = prefs.cameraMode,
        onSound = store::cycleSound,
        onOverview = {
            camera.overview()
            following = false
            overviewKey++
        },
        onCamera = {
            camera.pressCameraButton(prefs.cameraMode, budget)?.let { next ->
                container.navigationPreferencesStore.updateGuidance { it.copy(cameraMode = next) }
            }
            following = camera.following
        },
        modifier = modifier,
        large = large,
        ) }

    if (dash) {
        val puck = state.progress?.puck?.takeIf { it.snapped }
        val road = state.route?.let { r -> puck?.let { roadLabel(r, it.s) } }?.let { roadText(it, t) }
        Box(Modifier.fillMaxSize()) {
            StatusBarScrim()
            GuidanceAnnouncer()
            GuidanceDashLayout(
                expanded = sheetOpen,
                mapPanel = panel in MAP_PANELS,
                onExpandedChange = { open -> if (open) expandSheet() else closePanel() },
                onColumnEnd = { canvas.guidanceStartPadding = it },
                banner = {
                    Column(Modifier.onGloballyPositioned { bannerBottom = it.boundsInRoot().bottom }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        bannerStack()
                    }
                },
                speed = { roomy -> speedPanel(Modifier, roomy) },
                buttons = { roomy -> mapButtons(Modifier, roomy) },
                road = { if (road != null && following && state.transit !is TransitStage.Riding) RoadNamePill(road) },
                cardModifier = Modifier.predictiveBackSheet(sheetBack),
                sheet = sheetBody,
            )
        }
    } else {
        Box(Modifier.fillMaxSize()) {
            StatusBarScrim()
            GuidanceAnnouncer()
            Column(
                Modifier.statusBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp).onGloballyPositioned { bannerBottom = it.boundsInRoot().bottom },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { bannerStack() }
            val puck = state.progress?.puck?.takeIf { it.snapped }
            val road = state.route?.let { r -> puck?.let { roadLabel(r, it.s) } }?.let { roadText(it, t) }
            val sheetGap = with(density) { ((canvas.size?.second?.toFloat() ?: 0f) - sheetTop).coerceAtLeast(0f).toDp() }
            if (road != null && following && !sheetOpen && state.transit !is TransitStage.Riding) RoadNamePill(
                road,
                Modifier.align(Alignment.BottomCenter).padding(start = 88.dp, end = 88.dp, bottom = sheetGap + 12.dp),
            )
            if (!sheetOpen) speedPanel(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = sheetGap + 16.dp), false)
            if (!sheetOpen) mapButtons(Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = sheetGap + 16.dp), false)
            val belowBanner = with(density) { (bannerBottom - insets.getTop(density)).coerceAtLeast(0f).toDp() } + SHEET_TOP_GAP
            CompositionLocalProvider(LocalTopBarInset provides belowBanner) {
                BottomSheet(sheet, SHEET_PEEK, Modifier.fillMaxSize(), halfRatio = null, floating = false) { sheetBody() }
            }
        }
    }
}

/** How far below the banner the open sheet stops (`GuidanceSheet.vue`'s `SHEET_TOP_GAP`). */
private val SHEET_TOP_GAP = 20.dp

/** The phone sheet's summary, above the navigation bar. */
private val SHEET_PEEK = 120.dp
