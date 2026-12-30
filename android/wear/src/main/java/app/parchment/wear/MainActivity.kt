package app.parchment.wear

import android.icu.text.ListFormatter
import app.parchment.lib.identity.Handle
import app.parchment.lib.watch.WatchArrival
import app.parchment.wear.views.guidance.ArrivalFriend
import app.parchment.wear.views.guidance.ArrivalRow
import app.parchment.wear.views.guidance.ShareArrivalScreen
import androidx.compose.ui.res.stringResource
import app.parchment.wear.views.outdoors.MarkedLocationScreen
import app.parchment.wear.views.outdoors.MapOptionsScreen
import app.parchment.wear.components.t
import app.parchment.wear.components.map.MapPin
import androidx.compose.runtime.DisposableEffect
import android.Manifest
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import androidx.wear.compose.navigation.rememberSwipeDismissableNavHostState
import androidx.wear.compose.foundation.SwipeToDismissBoxState
import androidx.wear.compose.foundation.rememberSwipeToDismissBoxState
import app.parchment.wear.components.map.MapContent
import app.parchment.wear.components.map.MapPreview
import app.parchment.wear.components.map.MapSlot
import app.parchment.wear.views.map.MapScreen
import app.parchment.lib.map.lineLengthM
import app.parchment.lib.map.saveAreaBounds
import app.parchment.wear.lib.offline.AreaPhase
import app.parchment.wear.services.offline.PackDownloadWorker
import app.parchment.wear.views.offline.OfflineMapsScreen
import app.parchment.lib.watch.WatchCollection
import app.parchment.wear.views.collections.CollectionScreen
import app.parchment.wear.views.collections.CollectionsScreen
import app.parchment.wear.views.place.HoursScreen
import app.parchment.wear.views.place.PlaceScreen
import app.parchment.wear.views.place.PlaceViewModel
import app.parchment.wear.views.place.SaveScreen
import kotlinx.coroutines.flow.emptyFlow
import app.parchment.lib.watch.WatchCommand
import app.parchment.lib.watch.WatchFriend
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchStop
import app.parchment.lib.widgets.upcomingPlans
import app.parchment.types.Coordinates
import app.parchment.wear.lib.directions.RouteStep
import app.parchment.wear.lib.directions.TravelMode
import app.parchment.wear.lib.i18n.translate
import app.parchment.wear.lib.search.recentPlace
import app.parchment.wear.lib.transit.leaveByText
import app.parchment.wear.components.maneuverKindOf
import app.parchment.wear.services.auth.DeviceCodePoller
import app.parchment.wear.services.transit.WatchTransitService
import app.parchment.wear.theme.WearTheme
import app.parchment.wear.views.account.AccountScreen
import app.parchment.wear.views.friends.FriendScreen
import app.parchment.wear.views.friends.FriendsScreen
import app.parchment.wear.views.guidance.GuidanceScreen
import app.parchment.wear.components.AmbientSupport
import app.parchment.wear.components.LocalAmbient
import app.parchment.wear.views.guidance.GuidanceMapPage
import app.parchment.wear.views.guidance.GuidanceViewModel
import app.parchment.wear.views.guidance.VoiceScreen
import app.parchment.wear.views.settings.ContinueOnWatchScreen
import app.parchment.wear.views.settings.GuideOnScreen
import app.parchment.lib.watch.VoiceMode
import app.parchment.wear.views.home.HomeDestination
import app.parchment.wear.views.home.HomeExtras
import app.parchment.wear.views.home.HomeScreen
import app.parchment.wear.views.home.HomeViewModel
import app.parchment.wear.views.home.SavedPlacesScreen
import app.parchment.wear.views.home.modeFor
import app.parchment.wear.views.route.RouteOverviewScreen
import app.parchment.wear.views.route.RouteViewModel
import app.parchment.wear.views.route.StepsScreen
import app.parchment.wear.lib.guidance.remainingSteps
import app.parchment.wear.views.search.SearchScreen
import app.parchment.wear.views.search.SearchViewModel
import app.parchment.wear.views.signin.SignInScreen
import app.parchment.wear.views.signin.SignInState
import app.parchment.wear.views.signin.SignInViewModel
import app.parchment.wear.views.signin.SigningInScreen
import app.parchment.wear.views.transit.LineScreen
import app.parchment.wear.views.transit.NearbyScreen
import app.parchment.wear.views.transit.NearbyViewModel
import app.parchment.wear.views.transit.StopScreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** Where a tile, complication or notification asked to open. */
    private val opened = MutableStateFlow<String?>(null)
    private val ambient = AmbientSupport(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (BuildConfig.FIXTURES) intent.getStringExtra(EXTRA_TILE_SERVER)?.let { container.tileServer = it }
        if (BuildConfig.FIXTURES) intent.getStringExtra(EXTRA_SERVER)?.let { container.signInServer = it }
        if (BuildConfig.FIXTURES && intent.getBooleanExtra(EXTRA_OFFLINE_ANY_NETWORK, false)) PackDownloadWorker.relaxed = true
        if (BuildConfig.FIXTURES) intent.getStringExtra(EXTRA_ALTITUDE)?.toDoubleOrNull()?.let { container.altimeter.fixedElevation = it }
        val fixture = if (BuildConfig.FIXTURES) intent.getStringExtra(EXTRA_FIXTURE)?.let { WatchFixtures.apply(it, container) } else null
        opened.value = intent.getStringExtra(EXTRA_OPEN)
        setContent {
            val context by container.store.context.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalAmbient provides ambient) {
                WearTheme(light = context?.settings?.light == true && !ambient.ambient) { WatchApp(container, fixture, opened) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(EXTRA_OPEN)?.let { opened.value = it }
    }

    override fun onStart() {
        super.onStart()
        container.scope.launch { container.phone.send(WatchCommand.WatchActive(true)) }
        if (container.sessions.session.value != null) container.guide.restore()
        if (container.sessions.session.value != null) container.scope.launch { container.library.refresh(maxAgeMs = REOPEN_REFRESH_MS) }
    }

    override fun onStop() {
        super.onStop()
        container.scope.launch { container.phone.send(WatchCommand.WatchActive(false)) }
    }

    companion object {
        const val EXTRA_FIXTURE = "watch-fixture"
        const val EXTRA_TILE_SERVER = "tile-server"
        const val EXTRA_SERVER = "server"
        const val EXTRA_OFFLINE_ANY_NETWORK = "offline-any-network"
        /** A barometer reading for emulators, which have none (31n). */
        const val EXTRA_ALTITUDE = "altitude"
        private const val REOPEN_REFRESH_MS = 60_000L
        const val EXTRA_OPEN = "open"
        const val OPEN_GUIDANCE = "guidance"
        const val OPEN_NEARBY = "nearby"
        const val OPEN_SEARCH = "search"
        const val OPEN_ROUTE = "route"
        const val OPEN_OFFLINE = "offline"
    }
}

private const val SIGNING_IN_MS = 1_500L

@Composable
private fun WatchApp(container: WearContainer, fixture: Fixture?, opened: MutableStateFlow<String?>) {
    val scope = rememberCoroutineScope()
    val deps = remember { fixture?.deps ?: LiveDeps(container) }
    val session by container.sessions.session.collectAsStateWithLifecycle()
    val phone by container.phone.phone.collectAsStateWithLifecycle()
    var signingInAs by remember { mutableStateOf(fixture?.signingInAs) }
    val swipe = rememberSwipeToDismissBoxState()
    LaunchedEffect(Unit) {
        container.sessions.session.drop(1).collect { next ->
            if (next != null) {
                signingInAs = next.handle ?: ""
                delay(SIGNING_IN_MS)
                signingInAs = null
            }
        }
    }
    AppScaffold {
        when {
            signingInAs != null -> SigningInScreen(signingInAs?.ifEmpty { null })
            session == null -> {
                val signIn = remember {
                    SignInViewModel(
                        scope,
                        requestFromPhone = { container.auth.requestFromPhone() },
                        openOnPhone = container.phone::openOnPhone,
                        requestCode = { container.auth.deviceCodes.request(container.auth.deviceId, container.auth.model) },
                        awaitCode = { DeviceCodePoller(container.auth.deviceCodes::poll).await(it) },
                        adopt = container.auth::adoptGrant,
                        sendEmailCode = container.auth::sendEmailCode,
                        verifyEmailCode = container.auth::verifyEmailCode,
                        initial = fixture?.signIn ?: SignInState.Idle,
                    )
                }
                SignInScreen(signIn, phoneInReach = deps.phoneInReach ?: (phone != null))
            }
            else -> SignedIn(container, deps, fixture?.start ?: HOME, fixture?.map, opened, swipe, phoneInReach = deps.phoneInReach ?: (phone != null))
        }
    }
}

@Composable
private fun SignedIn(
    container: WearContainer,
    deps: WatchDeps,
    start: String,
    startMap: MapContent?,
    opened: MutableStateFlow<String?>,
    swipe: SwipeToDismissBoxState,
    phoneInReach: Boolean,
) {
    val scope = rememberCoroutineScope()
    val androidContext = LocalContext.current
    val translate = remember(androidContext) { androidContext.translate() }
    val nav = rememberSwipeDismissableNavController()
    val context by container.store.context.collectAsStateWithLifecycle()
    val phoneContext by container.store.phone.collectAsStateWithLifecycle()
    val received by container.store.guidance.collectAsStateWithLifecycle()
    val routeSteps by container.store.steps.collectAsStateWithLifecycle()
    val glance by container.glance.data.collectAsStateWithLifecycle()
    val session by container.sessions.session.collectAsStateWithLifecycle()
    val mapStyle by produceState<String?>(null, session?.server) { value = container.mapStyleJson() }
    val here = suspend { deps.here()?.let { Coordinates(it.lat, it.lng) } }
    val home = remember { HomeViewModel(scope, deps::here, deps::estimate) }
    val local by container.guide.session.state.collectAsStateWithLifecycle()
    val guideSettings by container.guide.settings.values.collectAsStateWithLifecycle()
    val guidance = remember {
        GuidanceViewModel(scope, { container.phone.send(it) }, object : GuidanceViewModel.LocalControls {
            override val active get() = container.guide.session.isActive
            override fun toggleMute() = container.guide.session.toggleMute()
            override fun end() = container.guide.end()
            override fun settleHandoff() = container.guide.session.settleHandoff()
            override fun setVoice(voice: VoiceMode) {
                container.guide.session.setVoice(voice)
                container.guide.settings.setVoice(voice)
            }
        })
    }
    val shownGuidance = local?.state ?: received?.state
    val nearby = remember {
        NearbyViewModel(scope, here, deps::boards, deps::alerts, translate, WatchTransitService.NEARBY_RADIUS_M, cached = glance.nearby, saved = { cache -> container.glance.update { it.copy(nearby = cache) } }, bullets = deps::bullets)
    }
    var stop by remember { mutableStateOf<NearbyViewModel?>(null) }
    val search = remember {
        SearchViewModel(scope, here, deps::autocomplete, deps::category) { recent ->
            container.store.addRecent(recent)
            container.phone.send(WatchCommand.AddRecent(recent))
        }
    }
    var friend by remember { mutableStateOf<WatchFriend?>(null) }
    var fix by remember { mutableStateOf<Coordinates?>(null) }
    LaunchedEffect(Unit) { fix = here() }
    val metric = context?.settings?.metric ?: true
    var mapContent by remember { mutableStateOf(startMap ?: MapContent()) }
    fun openMap(content: MapContent) {
        mapContent = content
        nav.navigate(MAP)
    }
    val mapSlot: MapSlot = { content, modifier ->
        val live by remember(content.follow) { if (content.follow && deps.mapLocationGranted()) deps.fixes() else emptyFlow() }.collectAsStateWithLifecycle(null)
        MapPreview(content, mapStyle, live, container.images, metric, open = { openMap(content) }, modifier)
    }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    fun routeTo(place: WatchPlace, mode: TravelMode = modeFor(container.store.context.value, place)) =
        RouteViewModel(
            scope, place, mode, deps::here, deps::plans, deps::start,
            guidesHere = { container.guide.guidesHere(it, phoneInReach) },
            startHere = container.guide::startHere,
            preciseLocation = { container.location.preciseGranted },
        )
    var locationGranted by remember { mutableStateOf<(() -> Unit)?>(null) }
    val askPrecise = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) locationGranted?.invoke()
        locationGranted = null
    }
    val startRoute = start.substringBefore('/')
    var placePage by remember { mutableStateOf<PlaceViewModel?>(null) }
    var collection by remember { mutableStateOf<WatchCollection?>(null) }
    val server by container.store.server.collectAsStateWithLifecycle()
    val keys by container.keys.keys.collectAsStateWithLifecycle()
    val privateCollections by container.keys.collections.collectAsStateWithLifecycle()
    val privateAway = !phoneInReach && keys == null
    val arrivalTrip by container.arrival.trip.collectAsStateWithLifecycle()
    val arrivalQueued by container.arrival.queued.collectAsStateWithLifecycle()
    val arrivalFriends = keys?.friendKeys?.map { ArrivalFriend(it.handle, it.name?.ifBlank { null } ?: Handle.alias(it.handle)) }
        ?: context?.friends.orEmpty().map { ArrivalFriend(it.handle, it.name) }
    fun collections() = server?.collections.orEmpty() + privateCollections
    fun openPlace(place: WatchPlace) {
        placePage = PlaceViewModel(scope, place, deps::details, { fields, target ->
            container.places.save(fields, target)
            container.library.refresh()
        }, translate)
        nav.navigate(PLACE)
    }
    var route by remember {
        mutableStateOf(if (startRoute == ROUTE || startRoute == STEPS) container.store.place(start.substringAfter('/'))?.let { routeTo(it) } else null)
    }
    fun openRoute(place: WatchPlace, mode: TravelMode? = null) {
        route = mode?.let { routeTo(place, it) } ?: routeTo(place)
        nav.navigate(ROUTE)
    }
    fun openStop(saved: WatchStop) {
        stop = NearbyViewModel(scope, { Coordinates(saved.lat, saved.lng) }, deps::boards, deps::alerts, translate, WatchTransitService.STOP_RADIUS_M, maxStations = 1, bullets = deps::bullets)
        nav.navigate(STOP)
    }
    val ambient = LocalAmbient.current
    LaunchedEffect(shownGuidance?.let { it.active || it.arrived }) { ambient?.guiding(shownGuidance?.let { it.active || it.arrived } == true) }
    // Guidance started, on the phone or here: show it, from wherever the user is.
    LaunchedEffect(shownGuidance?.active) {
        if (shownGuidance?.active == true && nav.currentDestination?.route !in setOf(GUIDANCE, GUIDANCE_STEPS, VOICE)) {
            nav.navigate(GUIDANCE)
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(Unit) {
        opened.collect { destination ->
            when (destination?.substringBefore('/')) {
                MainActivity.OPEN_ROUTE -> container.store.place(destination.substringAfter('/'))?.let { openRoute(it) }
                MainActivity.OPEN_GUIDANCE, MainActivity.OPEN_NEARBY, MainActivity.OPEN_SEARCH, MainActivity.OPEN_OFFLINE -> nav.navigate(destination)
            }
            opened.value = null
        }
    }
    // The map sits above home, so a swipe from its edge goes back rather than closing the app.
    LaunchedEffect(Unit) { if (startRoute == MAP) nav.navigate(MAP) }
    val markedName = stringResource(R.string.watch__map__marked)
    var marked by remember { mutableStateOf<String?>(null) }
    SwipeDismissableNavHost(nav, startDestination = if (startRoute == MAP) HOME else startRoute, state = rememberSwipeDismissableNavHostState(swipe)) {
        composable(HOME) {
            val now = System.currentTimeMillis()
            val leaveBy = glance.leaveBy?.let { cache ->
                val shown = cache.destinations.firstOrNull { it.id == cache.shown }
                val plan = shown?.let { upcomingPlans(cache.plans, it.arriveByMs, now).firstOrNull() }
                if (shown != null && plan != null) leaveByText(plan, shown.arriveByMs, now, translate)?.let { mapOf(shown.id to it) } else null
            }.orEmpty()
            HomeScreen(
                context = context,
                guidance = shownGuidance,
                model = home,
                extras = HomeExtras(
                    nearestStation = glance.nearby?.stations?.firstOrNull()?.name,
                    leaveBy = leaveBy,
                    images = container.images,
                    phoneAway = privateAway,
                    watchRecentsOnly = phoneContext == null,
                    collections = collections().size,
                ),
                locationGranted = { deps.locationGranted },
            ) { destination ->
                when (destination) {
                    HomeDestination.Search -> nav.navigate(SEARCH)
                    HomeDestination.Map -> openMap(MapContent())
                    HomeDestination.Guidance -> nav.navigate(GUIDANCE)
                    HomeDestination.Nearby -> nav.navigate(NEARBY)
                    HomeDestination.Saved -> nav.navigate(SAVED)
                    HomeDestination.Friends -> nav.navigate(FRIENDS)
                    HomeDestination.Account -> nav.navigate(ACCOUNT)
                    HomeDestination.Offline -> nav.navigate(OFFLINE)
                    HomeDestination.Collections -> nav.navigate(COLLECTIONS)
                    is HomeDestination.Place -> openRoute(destination.place)
                    is HomeDestination.Recent -> recentPlace(destination.recent)?.let { openPlace(it) } ?: run {
                        search.search(destination.recent.query ?: destination.recent.title)
                        nav.navigate(SEARCH)
                    }
                }
            }
        }
        composable(MAP) {
            val online by container.conditions.online.collectAsStateWithLifecycle()
            val areas by container.offline.areas.collectAsStateWithLifecycle()
            val markedLocations by container.marked.locations.collectAsStateWithLifecycle()
            val recorded by container.backtrack.path.collectAsStateWithLifecycle()
            val elevation by container.altimeter.elevation.collectAsStateWithLifecycle()
            DisposableEffect(Unit) {
                scope.launch { container.altimeter.startElevation() }
                onDispose { container.altimeter.stopElevation() }
            }
            val content = mapContent.copy(pins = mapContent.pins + markedLocations.map { MapPin.marked(it, markedName) }, trail = recorded?.line.orEmpty())
            MapScreen(
                content, mapStyle, deps::fixes, deps::mapLocationGranted, fix, container.images, metric, swipe,
                search = { nav.navigate(SEARCH) },
                offline = !online,
                covered = { at -> container.corridor.covers(at.lat, at.lng) || areas.any { it.phase == AreaPhase.Ready && it.bounds.contains(at.lat, at.lng) } },
                saved = { screen -> areas.any { it.phase != AreaPhase.Failed && it.bounds.encloses(screen) } },
                saveArea = { camera, viewport -> container.scope.launch { container.offlineAreas.save(saveAreaBounds(camera, viewport)) } },
                openOptions = { nav.navigate(MAP_OPTIONS) },
                markHere = { here -> MapPin.marked(container.marked.mark(here.lat, here.lng, elevation), markedName).id.also { scope.launch { container.marked.flush() } } },
            ) { pin ->
                pin.markedId?.let { id ->
                    marked = id
                    return@MapScreen nav.navigate(MARKED)
                }
                val place = WatchPlace(pin.id, pin.name, pin.lat, pin.lng, kind = pin.kind, colour = pin.colour)
                if (pin.avatarKey != null) openRoute(place, TravelMode.Walking) else openPlace(place)
            }
        }
        composable(MAP_OPTIONS) {
            val recorded by container.backtrack.path.collectAsStateWithLifecycle()
            val live by remember { if (deps.mapLocationGranted()) deps.fixes() else emptyFlow() }.collectAsStateWithLifecycle(null)
            MapOptionsScreen(
                canMark = live != null,
                mark = {
                    live?.let { here -> container.marked.mark(here.lat, here.lng, container.altimeter.elevation.value) }
                    scope.launch { container.marked.flush() }
                    nav.popBackStack()
                },
                recording = recorded?.isRecording == true,
                record = {
                    container.startBacktrack(androidContext)
                    nav.popBackStack()
                },
                stop = container.backtrack::stop,
                canRetrace = recorded?.canRetrace == true && !container.guide.session.isActive,
                retrace = {
                    container.backtrack.retrace { translate("guidance.voice.maneuvers.$it") }?.let { (segment, profile) ->
                        container.guide.startRetrace(segment, profile, translate("watch.backtrack.title"))
                        nav.navigate(GUIDANCE)
                    }
                },
            )
        }
        composable(MARKED) {
            val live by remember { if (deps.mapLocationGranted()) deps.fixes() else emptyFlow() }.collectAsStateWithLifecycle(null)
            val markedLocations by container.marked.locations.collectAsStateWithLifecycle()
            markedLocations.firstOrNull { it.id == marked }?.let { location ->
                MarkedLocationScreen(
                    location, live, metric,
                    directions = { openRoute(WatchPlace("marked-${location.id}", markedName, location.lat, location.lng, kind = "flag")) },
                    delete = {
                        container.marked.delete(location.id)
                        nav.popBackStack()
                    },
                )
            }
        }
        composable(OFFLINE) {
            val areas by container.offline.areas.collectAsStateWithLifecycle()
            val unmetered by container.conditions.unmetered.collectAsStateWithLifecycle()
            val charging by container.conditions.charging.collectAsStateWithLifecycle()
            OfflineMapsScreen(
                areas, unmetered || PackDownloadWorker.relaxed, charging, needsCharging = !PackDownloadWorker.relaxed,
                open = { area ->
                    container.offlineAreas.touch(listOf(area.id))
                    openMap(MapContent(frame = area.bounds))
                },
                delete = { container.offlineAreas.delete(it.id) },
            )
        }
        composable(SAVED) { SavedPlacesScreen(context, home, phoneAway = privateAway) { openPlace(it) } }
        composable(PLACE) {
            placePage?.let { model ->
                PlaceScreen(
                    model, mapSlot,
                    openHours = { nav.navigate(HOURS) },
                    openSave = { nav.navigate(SAVE) },
                ) { openRoute(model.place) }
            }
        }
        composable(HOURS) {
            placePage?.let { model ->
                val ui by model.ui.collectAsStateWithLifecycle()
                HoursScreen(ui.page.week)
            }
        }
        composable(SAVE) {
            placePage?.let { model ->
                SaveScreen(collections()) { target ->
                    model.save(target)
                    nav.popBackStack()
                }
            }
        }
        composable(COLLECTIONS) {
            CollectionsScreen(collections(), phoneAway = privateAway) {
                collection = it
                nav.navigate(COLLECTION)
            }
        }
        composable(COLLECTION) {
            collection?.let { CollectionScreen(it, mapSlot) { place -> openPlace(place) } }
        }
        composable(ROUTE) {
            route?.let { model ->
                val ui by model.ui.collectAsStateWithLifecycle()
                LaunchedEffect(ui.plan) {
                    val line = ui.plan?.geometry?.map { Coordinates(it[1], it[0]) }.orEmpty()
                    if (lineLengthM(line) > CORRIDOR_FROM_M) container.corridor.prefetch(line)
                }
                RouteOverviewScreen(
                    model, mapSlot,
                    openSteps = { nav.navigate(STEPS) },
                    askLocation = { granted ->
                        locationGranted = granted
                        askPrecise.launch(Manifest.permission.ACCESS_FINE_LOCATION)
                    },
                    started = { if (nav.currentDestination?.route != GUIDANCE) nav.navigate(GUIDANCE) },
                    metric = metric,
                )
            }
        }
        composable(STEPS) {
            route?.let { model ->
                val ui by model.ui.collectAsStateWithLifecycle()
                StepsScreen(ui.plan?.steps.orEmpty(), context?.settings?.metric ?: true)
            }
        }
        composable(GUIDANCE) {
            val guided = local?.route ?: routeSteps
            GuidanceScreen(
                received, local, guidance, guided?.route.orEmpty(),
                map = { line, mode ->
                    GuidanceMapPage(
                        line, local, mode, fixes = { if (deps.mapLocationGranted()) deps.fixes() else emptyFlow() },
                        guideSettings.camera, container.guide.settings::setCamera, mapStyle, container.images, metric,
                    )
                },
                hasSteps = !guided?.steps.isNullOrEmpty(),
                headings = container.location::headings, metric = metric,
                openSteps = { nav.navigate(GUIDANCE_STEPS) },
                openVoice = { nav.navigate(VOICE) },
                arrival = ArrivalRow(
                    sharingWith = arrivalTrip?.takeIf { it.state == WatchArrival.State.onTheWay }?.let { trip ->
                        val names = arrivalFriends.associate { Handle.canonical(it.handle) to it.name }
                        ListFormatter.getInstance().format(trip.handles.map { names[Handle.canonical(it)] ?: Handle.alias(it) })
                    },
                    queued = arrivalQueued,
                    canShare = arrivalFriends.isNotEmpty(),
                    open = { nav.navigate(SHARE_ARRIVAL) },
                ),
            ) {
                nav.popBackStack(HOME, inclusive = false)
            }
        }
        composable(SHARE_ARRIVAL) {
            ShareArrivalScreen(arrivalFriends) { handles ->
                (local?.state ?: received?.state)?.let { state -> scope.launch { container.arrival.share(handles, state) } }
                nav.popBackStack()
            }
        }
        composable(VOICE) {
            local?.let { session ->
                VoiceScreen(session.voice) { voice ->
                    guidance.setVoice(voice)
                    nav.popBackStack()
                }
            }
        }
        composable(GUIDE_ON) { GuideOnScreen(guideSettings, container.guide.settings::setGuideOnWatch) }
        composable(CONTINUE_ON_WATCH) { ContinueOnWatchScreen(guideSettings, container.guide.settings::setContinueOnWatch) }
        composable(GUIDANCE_STEPS) {
            val all = (local?.route ?: routeSteps)?.steps.orEmpty()
            val steps = remainingSteps(all, local?.stepIndex).map { RouteStep(maneuverKindOf(it.maneuverIcon) ?: app.parchment.lib.directions.ManeuverKind.Straight, it.text, it.distanceMeters, it.exit) }
            StepsScreen(steps, context?.settings?.metric ?: true)
        }
        composable(ACCOUNT) {
            AccountScreen(
                context?.account?.handle,
                openGuideOn = { nav.navigate(GUIDE_ON) },
                openContinueOnWatch = { nav.navigate(CONTINUE_ON_WATCH) },
                auth = container.auth,
            ) { scope.launch { container.auth.signOut() } }
        }
        composable(SEARCH) {
            SearchScreen(search, context?.recents.orEmpty(), watchRecentsOnly = phoneContext == null, context?.settings?.metric ?: true) { openPlace(it) }
        }
        composable(NEARBY) {
            NearbyScreen(nearby, context?.savedStops.orEmpty(), openLine = { station, line -> nearby.select(station, line); nav.navigate(LINE) }, openStop = ::openStop)
        }
        composable(STOP) {
            stop?.let { model -> StopScreen(model) { station, line -> nearby.select(station, line); nav.navigate(LINE) } }
        }
        composable(LINE) {
            val selected by nearby.selected.collectAsStateWithLifecycle()
            val ui by nearby.ui.collectAsStateWithLifecycle()
            LineScreen(selected, selected?.line?.routeId?.let { ui.alerts[it] }) { station, line, at ->
                askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                container.ongoing.countdown("${line.bullet.label} · ${line.headsign}", station.name, at)
            }
        }
        composable(FRIENDS) {
            LaunchedEffect(keys != null) {
                while (keys != null) {
                    container.keys.refreshFriends()
                    delay(app.parchment.wear.stores.FRIENDS_POLL_MS)
                }
            }
            FriendsScreen(
                context?.friends.orEmpty(), fix, context?.settings?.metric ?: true, container.images,
                companionOnly = context?.friends.isNullOrEmpty() && privateAway, noLock = !container.canKeepSecrets(),
            ) {
                friend = it
                nav.navigate(FRIEND)
            }
        }
        composable(FRIEND) {
            friend?.let { f ->
                FriendScreen(
                    f, fix, metric, container.images, mapSlot,
                ) {
                    openRoute(WatchPlace("friend-${f.handle}", f.name, f.lat, f.lng), TravelMode.Walking)
                }
            }
        }
    }
}

private const val HOME = "home"
private const val MAP_OPTIONS = "map-options"
private const val MARKED = "marked"
private const val OFFLINE = MainActivity.OPEN_OFFLINE
private const val CORRIDOR_FROM_M = 1_000.0
private const val SAVED = "saved"
private const val MAP = "map"
private const val ROUTE = MainActivity.OPEN_ROUTE
private const val STEPS = "steps"
private const val GUIDANCE = MainActivity.OPEN_GUIDANCE
private const val GUIDANCE_STEPS = "guidance-steps"
private const val VOICE = "voice"
private const val SHARE_ARRIVAL = "share-arrival"
private const val GUIDE_ON = "guide-on"
private const val CONTINUE_ON_WATCH = "continue-on-watch"
private const val ACCOUNT = "account"
private const val SEARCH = MainActivity.OPEN_SEARCH
private const val NEARBY = MainActivity.OPEN_NEARBY
private const val STOP = "stop"
private const val LINE = "line"
private const val FRIENDS = "friends"
private const val FRIEND = "friend"
private const val PLACE = "place"
private const val HOURS = "hours"
private const val SAVE = "save"
private const val COLLECTIONS = "collections"
private const val COLLECTION = "collection"
