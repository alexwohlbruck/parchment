package app.parchment

import app.parchment.lib.moderation.ReportTarget
import app.parchment.services.moderation.ModerationService
import app.parchment.stores.moderation.BlocksStore
import kotlinx.coroutines.flow.StateFlow
import app.parchment.lib.guidance.FreeMode
import app.parchment.services.weather.WeatherService
import app.parchment.services.map.OfflineAreaNamer
import app.parchment.stores.weather.WeatherStore
import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import app.parchment.stores.map.LastMapEngine
import app.parchment.components.map.engine.resselEngine
import app.parchment.lib.map.MapEngineId
import app.parchment.components.shell.LaunchTiming
import app.parchment.components.shell.LaunchSplash
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.components.ui.LocalPowerSaver
import androidx.core.app.NotificationManagerCompat
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.WorkManager
import app.parchment.components.ui.errorMessage
import app.parchment.components.widgets.GlanceWidgetSurfaces
import app.parchment.lib.AppInfo
import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ApiException
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.geo.GriddedCity
import app.parchment.lib.geo.parseGriddedCities
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.SimulationScript
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.identity.Handle
import app.parchment.lib.identity.RecoveryWords
import app.parchment.lib.integrations.DawarichConfig
import app.parchment.lib.library.bookmarkSeed
import app.parchment.lib.library.deriveExternalIds
import app.parchment.lib.library.pointAsBookmark
import app.parchment.lib.library.savedPlaceSeed
import app.parchment.lib.offline.LayerOptions
import app.parchment.lib.place.savedPlaceId
import app.parchment.lib.platform.shareCollections
import app.parchment.lib.platform.systemSearchEntries
import app.parchment.lib.recents.committedSearchEntry
import app.parchment.lib.router.PublicLinkTarget
import app.parchment.lib.settings.SettingsIndex
import app.parchment.lib.settings.SettingsIndexPage
import app.parchment.lib.streetview.MAPILLARY
import app.parchment.lib.vehicles.Vehicles
import app.parchment.services.ask.AskService
import app.parchment.services.ask.AskStream
import app.parchment.services.ask.OpenRouterConnectService
import app.parchment.services.auth.AccessTokenService
import app.parchment.services.auth.AuthBootstrap
import app.parchment.services.auth.AuthService
import app.parchment.services.auth.BootstrapStep
import app.parchment.services.auth.DeviceStore
import app.parchment.services.auth.LiveAccessTokenService
import app.parchment.services.auth.PasskeyService
import app.parchment.services.auth.UserCacheService
import app.parchment.services.car.CarPlanner
import app.parchment.services.connectivity.ConnectivityService
import app.parchment.services.device.CompassService
import app.parchment.services.devices.DevicesService
import app.parchment.services.devices.LocationRequestAnswerer
import app.parchment.services.devices.LookNotifications
import app.parchment.services.devices.PushRegistration
import app.parchment.stores.devices.DevicesStore
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import app.parchment.services.platform.SharedPlaceService
import app.parchment.services.platform.MapLinkService
import app.parchment.services.platform.PlatformShortcuts
import app.parchment.services.platform.SystemSearchIndex
import app.parchment.services.platform.DirectionsHomeTile
import app.parchment.services.platform.PlatformSnapshotStore
import app.parchment.services.widgets.TripMemoryRecorder
import app.parchment.services.widgets.WidgetStore
import app.parchment.services.widgets.WidgetSurfaces
import app.parchment.services.widgets.WidgetRefreshWorker
import app.parchment.services.transit.DepartureNotification
import app.parchment.stores.map.MapContextMenuStore
import app.parchment.stores.map.IsochroneStore
import app.parchment.stores.map.MapToolsStore
import app.parchment.services.isochrone.IsochroneService
import app.parchment.services.directions.DirectionsService
import app.parchment.services.friends.FriendsService
import app.parchment.services.friends.LocationShareService
import app.parchment.services.guidance.AndroidGuidanceDevice
import app.parchment.services.guidance.CorridorService
import app.parchment.services.guidance.DockService
import app.parchment.services.guidance.DockSource
import app.parchment.services.guidance.FacingService
import app.parchment.services.guidance.FillingDockSource
import app.parchment.services.guidance.RerouteService
import app.parchment.services.guidance.RideTraceFiles
import app.parchment.services.guidance.RoutePrefetchService
import app.parchment.services.guidance.RouteSearchService
import app.parchment.services.guidance.SimulatedLocation
import app.parchment.services.guidance.TransitGuidanceService
import app.parchment.services.guidance.TransitScenarioKind
import app.parchment.services.guidance.TransitScenarios
import app.parchment.services.identity.FixtureSeed
import app.parchment.services.identity.IdentityService
import app.parchment.services.identity.KeyManagementService
import app.parchment.services.identity.PasskeySlotService
import app.parchment.services.identity.PersonalBlobService
import app.parchment.services.identity.RevocationsService
import app.parchment.services.identity.SeedStorage
import app.parchment.services.integrations.IntegrationsService
import app.parchment.services.integrations.LiveIntegrationsService
import app.parchment.services.integrations.RoutingEnginesService
import app.parchment.services.layers.LayersService
import app.parchment.services.library.BookmarksService
import app.parchment.services.library.CanvasesService
import app.parchment.services.library.CollectionsService
import app.parchment.services.library.PublicLinksService
import app.parchment.services.library.RoutesService
import app.parchment.services.library.SavedTripsService
import app.parchment.services.library.SharingService
import app.parchment.services.locationhistory.DawarichUploader
import app.parchment.services.locationhistory.LocationRecorder
import app.parchment.services.map.BasemapStyleService
import app.parchment.services.map.BundledWebFiles
import app.parchment.services.map.DayNightImages
import app.parchment.services.map.LocalWebFileInterceptor
import app.parchment.services.map.MapEngineAssets
import app.parchment.services.map.StyleCache
import app.parchment.services.offline.OfflineDownloadWorker
import app.parchment.services.offline.OfflineEngine
import app.parchment.services.offline.OfflineFiles
import app.parchment.services.offline.OfflineGlyphs
import app.parchment.services.offline.OfflineMapSources
import app.parchment.services.offline.OfflinePackService
import app.parchment.services.offline.OfflineRegionRepository
import app.parchment.services.offline.OfflineStyleInterceptor
import app.parchment.services.offline.TileSampleService
import app.parchment.services.place.ArrivalPointsService
import app.parchment.services.place.BookingService
import app.parchment.services.place.ListingsService
import app.parchment.services.place.MangroveReviewService
import app.parchment.services.place.MangroveSignInFlow
import app.parchment.services.place.PlaceService
import app.parchment.services.place.PlaceTypesService
import app.parchment.services.place.WhatFreeWordsService
import app.parchment.services.preferences.PreferencesService
import app.parchment.services.realtime.OkHttpRealtimeTransport
import app.parchment.services.realtime.RealtimeBootstrap
import app.parchment.services.realtime.RealtimeEvents
import app.parchment.services.realtime.RealtimeService
import app.parchment.services.realtime.ThrowingRealtimeOwner
import app.parchment.services.realtime.mintRealtimeTicket
import app.parchment.services.search.SearchService
import app.parchment.services.speech.SpeechService
import app.parchment.services.storage.AccountScope
import app.parchment.services.storage.DeviceAccountDatabases
import app.parchment.services.storage.DeviceDatabase
import app.parchment.services.storage.SecureStore
import app.parchment.services.storage.ServerDocumentCache
import app.parchment.services.storage.removeLegacyCaches
import app.parchment.services.streetview.MapillaryGraph
import app.parchment.services.streetview.StreetImageryService
import app.parchment.services.sync.DebugEchoMutation
import app.parchment.services.sync.MutationQueue
import app.parchment.services.sync.MutationRegistry
import app.parchment.stores.ConnectivityStore
import app.parchment.stores.identity.IdentityStore
import app.parchment.stores.IntegrationsRealtime
import app.parchment.stores.directions.RoutingEnginesStore
import app.parchment.stores.StoredSessionCache
import app.parchment.stores.SyncStore
import app.parchment.services.map.PhotorealisticAuthInterceptor
import app.parchment.services.sync.registerLibraryMutations
import app.parchment.services.system.AppStrings
import app.parchment.services.system.HealthService
import app.parchment.services.system.lastKnownLocation
import app.parchment.services.timeline.TimelineService
import app.parchment.services.transit.PortolanService
import app.parchment.services.transit.TransitAlertsService
import app.parchment.services.transit.TransitDeparturesService
import app.parchment.services.transit.TransitRoutesService
import app.parchment.services.transit.TransitVehiclesService
import app.parchment.services.user.AdminService
import app.parchment.services.user.LiveAdminService
import app.parchment.services.user.UserService
import app.parchment.stores.AboutStore
import app.parchment.services.vehicles.VehiclesService
import app.parchment.stores.AppStore
import app.parchment.stores.AuthStore
import app.parchment.stores.DeviceIdStore
import app.parchment.stores.HistoryStore
import app.parchment.stores.LayerAppearanceStore
import app.parchment.stores.LayersStore
import app.parchment.stores.notes.NotesStore
import app.parchment.stores.map.CentrePinStore
import app.parchment.services.osm.NotesService
import app.parchment.services.osm.OsmAccountService
import app.parchment.services.osm.QuickEditService
import app.parchment.stores.MapStore
import app.parchment.stores.MapTimeStore
import app.parchment.stores.NoticeAction
import app.parchment.stores.PreferenceStorage
import app.parchment.stores.ServerStore
import app.parchment.stores.PowerStore
import app.parchment.stores.ThemeStore
import app.parchment.stores.ask.AskHistoryStore
import app.parchment.stores.ask.AskStore
import app.parchment.stores.directions.DirectionsStore
import app.parchment.stores.friends.FriendKeyPinsStore
import app.parchment.stores.friends.FriendLocationsStore
import app.parchment.stores.friends.FriendsStore
import app.parchment.stores.friends.LocationSharingStore
import app.parchment.stores.guidance.DockWatchSession
import app.parchment.stores.guidance.GuidancePermissionStore
import app.parchment.stores.guidance.GuidanceSnapshot
import app.parchment.stores.guidance.GuidanceStatus
import app.parchment.stores.guidance.GuidanceStore
import app.parchment.stores.guidance.RoutePreviewStore
import app.parchment.stores.identity.IdentityStatus
import app.parchment.stores.identity.KeyManagementStore
import app.parchment.stores.identity.RevocationsStore
import app.parchment.stores.integrations.IntegrationsStore
import app.parchment.stores.library.BookmarksRealtime
import app.parchment.stores.library.BookmarksStore
import app.parchment.stores.library.CanvasesStore
import app.parchment.stores.library.CollectionKeysStore
import app.parchment.stores.library.CollectionsRealtime
import app.parchment.stores.library.CollectionsStore
import app.parchment.stores.library.EncryptedPointsRealtime
import app.parchment.stores.library.LayerEditsStore
import app.parchment.stores.library.PrivatePointsStore
import app.parchment.stores.library.RoutesStore
import app.parchment.stores.library.SavedPlaces
import app.parchment.stores.library.SavedTripsStore
import app.parchment.stores.library.SharingStore
import app.parchment.stores.locationhistory.LocationRecordingStore
import app.parchment.stores.offline.OfflinePlatform
import app.parchment.stores.offline.OfflineStore
import app.parchment.stores.place.CategoryPaletteStore
import app.parchment.stores.place.CategoryStore
import app.parchment.stores.place.MangroveStore
import app.parchment.stores.place.PlaceStore
import app.parchment.stores.place.PlaceTypeLabelsStore
import app.parchment.stores.preferences.AppPreferences
import app.parchment.stores.preferences.AskPreferencesStore
import app.parchment.stores.preferences.DeviceOnlyStore
import app.parchment.stores.preferences.NavigationPreferencesStore
import app.parchment.stores.preferences.PreferencesRealtime
import app.parchment.stores.recents.RecentsStore
import app.parchment.stores.search.SearchStore
import app.parchment.stores.timeline.PlaceVisitsStore
import app.parchment.stores.timeline.TimelineStore
import app.parchment.stores.transit.PortolanStore
import app.parchment.stores.transit.TransitAlertsStore
import app.parchment.stores.vehicles.VehiclesStore
import app.parchment.types.Coordinates
import app.parchment.types.OfflineSourceKind
import app.parchment.types.PermissionId
import app.parchment.types.Place
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Dispatcher
import okhttp3.OkHttpClient

private val Context.preferences by preferencesDataStore(name = "preferences")

/** How long after a lost session a relaunch still offers to continue it. */
private const val GUIDANCE_RESUME_MS = 30 * 60_000L
private const val SCENARIO_ITINERARY_DELAY_MS = 6_000L
private const val SHARE_TARGETS_DEBOUNCE_MS = 5_000L

/** The first frame waits no longer than this for the device's own settings. */
private const val KNOWN_WAIT_MS = 1_500L
/** What can wait for the map waits no longer than this. */
private const val QUICK_START_WAIT_MS = 3_000L

/** OkHttp allows 5 calls per host, which queues a screenful of tiles; MapLibre's own client allows 20. */
private const val MAP_REQUESTS_PER_HOST = 20

private val FREE_ROAM_MODE = stringPreferencesKey("free-roam-mode")

@OptIn(kotlinx.coroutines.FlowPreview::class)
class AppContainer(context: Context, private val lastMapEngine: LastMapEngine = LastMapEngine(context)) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Work that has to outlive the screen that started it, such as a canvas's last save on the way out. */
    val appScope: CoroutineScope get() = scope

    val storage = PreferenceStorage(context.preferences, scope)
    private val deviceStore = DeviceStore(SecureStore.sessions(context))
        // Opened ahead on another thread, so the main one finds the session's token ready. Another server's opens when asked.
        .also { store -> scope.launch(Dispatchers.IO) { store.token(AppInfo.defaultServer.url) } }
    val secrets = SecureStore.secrets(context)
    val api = ApiClient(AppInfo.defaultServer.url, AppInfo.userAgent, deviceStore::token)
    val healthService = HealthService(api)
    private val passkeyService = PasskeyService()
    val authService = AuthService(api, passkeyService)
    val userService = UserService(api)

    val connectivity = ConnectivityService(scope, probe = ::probeServer, log = { if (realtimeLog) Log.d(CONNECTIVITY_TAG, it) },
        onFreshNetwork = { scope.launch(Dispatchers.IO) { api.dropConnections() } })
    val connectivityStore = ConnectivityStore(connectivity)

    private val deviceDatabase by lazy { DeviceDatabase.open(context) }
    val serverDocuments = ServerDocumentCache({ deviceDatabase.serverDocuments() }, AppInfo.VERSION)
    val accountScope = AccountScope(DeviceAccountDatabases(context), secrets)

    /** `--ez allow-screenshots true` (debug): the recovery words skip `FLAG_SECURE`, so the spec's screenshots can be taken. */
    @Volatile var allowSecureScreenshots = false

    /** `--es tile-status-fixture <scenario>` (debug): the dashboard tiles' statuses (30). */
    @Volatile var tileStatusFixture: String? = null

    /** `--es ask-fixture <scenario>` (debug): Ask answers from the stand-in, signed in or not. */
    @Volatile var askFixture = false

    fun useAskFixture(backend: app.parchment.services.ask.AskBackend) {
        askFixture = true
        askService.backend = backend
    }

    /** `--ez timeline-fixture true` (debug): Timeline and place visits answer from `TimelineFixture`, with no tracker. */
    @Volatile var timelineFixture = false

    /** The settings pages' backends; `--ez admin-fixture true` (debug) swaps in `AdminFixture`. */
    var adminService: AdminService = LiveAdminService(api)
    var integrationsService: IntegrationsService = LiveIntegrationsService(api)
    var accessTokenService: AccessTokenService = LiveAccessTokenService(api)

    /** `--ez friends-fixture true`: Lookout, friend markers and vehicles answer from fixtures. */
    @Volatile var friendsFixture = false

    /** `--realtime-log`: state changes and frames in logcat. */
    @Volatile var realtimeLog = false
    val realtimeEvents = RealtimeEvents { message, error -> Log.w(REALTIME_TAG, message, error) }
    val realtime = RealtimeService(
        transport = OkHttpRealtimeTransport(api.webSocketClient()),
        mintTicket = api::mintRealtimeTicket,
        server = { accountScope.current.value?.server },
        events = realtimeEvents,
        connectivity = connectivity,
        scope = scope,
        log = { if (realtimeLog) Log.d(REALTIME_TAG, it) },
    )

    val mutationRegistry = MutationRegistry()
    val mutationQueue = MutationQueue(mutationRegistry, connectivity, scope)
    val syncStore: SyncStore by lazy {
        SyncStore(mutationQueue, scope, isOffline = { connectivity.isOffline }) { key, args, review ->
            historyStore.show(strings.t(key, args), NoticeAction(strings.t("offline.sync.reviewAction"), review))
        }
    }

    private val http = OkHttpClient()
    val basemapStyleService = BasemapStyleService(
        BundledWebFiles(context.assets),
        StyleCache(File(context.cacheDir, "basemap")),
        http,
    )

    /** Images from anywhere on the web, sent with a User-Agent naming the app. */
    val imageHttpClient: OkHttpClient = http.newBuilder()
        .addInterceptor { chain ->
            chain.proceed(chain.request().newBuilder().header("User-Agent", "${AppInfo.NAME_SHORT}/${AppInfo.VERSION} (Android)").build())
        }
        .build()

    /** The web's settings tree, for the Settings root and its search. */
    val settingsIndex: List<SettingsIndexPage> by lazy {
        basemapStyleService.bundledDataFile("settings-index.json")?.let(SettingsIndex::parse).orEmpty()
    }

    /** Cities whose street grid the map's rotation snaps to. */
    val griddedCities: List<GriddedCity> by lazy {
        basemapStyleService.bundledDataFile("gridded-cities.json")?.let(::parseGriddedCities).orEmpty()
    }

    val dayNightImages = DayNightImages(File(context.cacheDir, "daynight"))

    val mapEngineAssets = MapEngineAssets(context.assets)

    val offlineFiles = OfflineFiles.create(context)
    private val offlineGlyphs = OfflineGlyphs(offlineFiles, http, scope)

    /** The map engine's client: web files the device has, and saved areas' region styles, are answered locally. */
    val mapHttpClient: OkHttpClient = http.newBuilder()
        .dispatcher(Dispatcher().apply { maxRequestsPerHost = MAP_REQUESTS_PER_HOST })
        .addInterceptor(OfflineStyleInterceptor(offlineFiles))
        .addInterceptor(LocalWebFileInterceptor(ServerPreset.entries.map { it.webOrigin }.toSet()) { path -> basemapStyleService.find(path) ?: offlineGlyphs.find(path) })
        .addInterceptor(offlineGlyphs.offlineFallback)
        .addInterceptor(PhotorealisticAuthInterceptor({ api.baseUrl }, deviceStore::token))
        .build()

    val tileSampleService = TileSampleService(http)
    val offlineMapSources = OfflineMapSources(basemapStyleService) { context.assets.list("web/fonts").orEmpty().toSet() }
    val offlineEngine = OfflineEngine()
    val offlinePacks = OfflinePackService(context.applicationContext, scope, online = { !connectivity.isOffline })

    val themeStore = ThemeStore(storage)
    val powerStore = PowerStore(context, storage)
    val mapStore = MapStore(storage)
    val appStore = AppStore(storage)
    val shadeTuner = app.parchment.stores.developer.ShadeTunerStore()
    val aboutStore = AboutStore(context.assets, app.parchment.services.about.GitHubReleasesService(http))
    val deviceIdStore = DeviceIdStore(storage)
    val serverStore = ServerStore(storage, api, healthService, AppInfo.defaultServer.url, AppInfo.presetServers.map { it.url })
    private val sessionCache = StoredSessionCache(storage)
    private val userCache = UserCacheService(realtime, accountScope, authService, deviceStore, sessionCache) { mangroveStore.revoke(it) }
    val placeService = PlaceService(api, scope)
    val weatherStore = WeatherStore(WeatherService(api))
    val arrivalPointsService = ArrivalPointsService(api)

    /** `bootstrapAuthenticatedUser`, in the web's order, for the features the app has. */
    private val authBootstrap = AuthBootstrap(
        steps = listOf(
            BootstrapStep("identity") { identityStore.refresh() },
            BootstrapStep("layers") { layersStore.refreshSignedIn() },
            BootstrapStep("bookmarks", LIBRARY_READ) { bookmarksStore.refresh() },
            BootstrapStep("friends", SOCIAL_READ) { friendsStore.loadAll() },
            BootstrapStep("collections", LIBRARY_READ) { collectionsStore.refresh() },
            BootstrapStep("categories") { categoryPaletteStore.refresh() },
            BootstrapStep("recents", LIBRARY_READ) { recentsStore.hydrate() },
            BootstrapStep("vehicles") { vehiclesStore.refresh() },
            BootstrapStep("blocks") { blocksStore.refresh() },
        ),
        realtime = realtime,
        queue = mutationQueue,
        scope = scope,
    )
    val identityService = IdentityService(api)
    val personalBlobService = PersonalBlobService(api, identityService)
    private val recoveryWords by lazy { RecoveryWords(context.assets.open("bip39-english.txt").bufferedReader().readLines().filter { it.isNotBlank() }) }
    val identityStore = IdentityStore(
        identityService,
        SeedStorage(secrets, deviceIdStore::deviceId, identityService::wrapSecret),
        PasskeySlotService(authService, identityService),
        personalBlobService,
        words = { recoveryWords },
    ).apply { fixtureSeed = FixtureSeed.load(context) }
    val strings = AppStrings(context)
    val offlineAreaNamer by lazy { OfflineAreaNamer(api, strings) }
    val departureCountdowns by lazy { DepartureNotification(context.applicationContext, strings) { watchLink.hasWatch } }
    val historyStore = HistoryStore(scope) { strings.t(it) }
    val friendKeyPinsStore = FriendKeyPinsStore(identityStore::seedForReading)
    /** `canReadSocial`: the Friends and Invitations content, and every friends request. */
    val canReadSocial = { friendsFixture || authStore.permissions.value.let { it.isEmpty() || SOCIAL_READ in it } }
    val friendsStore = FriendsStore(scope, FriendsService(api), identityStore, friendKeyPinsStore, canReadSocial)
    private val locationShareService = LocationShareService(api)
    val friendLocationsStore = FriendLocationsStore(scope, locationShareService, friendsStore, identityStore, friendKeyPinsStore, canReadSocial)
        .also { locations -> friendsStore.afterKeySync = locations::fetch }
    val vehiclesStore = VehiclesStore(VehiclesService(api))
    val moderationService = ModerationService(api)
    val blocksStore = BlocksStore(moderationService)
    val locationSharingStore = LocationSharingStore(
        context.applicationContext, scope, accountScope, locationShareService, friendsStore, identityStore, friendKeyPinsStore, canReadSocial,
        onError = { historyStore.error(errorMessage(it, context.resources)) },
    )
    private val devicesService = DevicesService(api)
    val devicesStore = DevicesStore(context.applicationContext, scope, devicesService, identityStore, deviceIdStore)
    val locationRequestAnswerer = LocationRequestAnswerer(context.applicationContext, devicesService, devicesStore, locationSharingStore) {
        accountScope.current.value?.server
    }
    private val devicesContext = context.applicationContext
    private val pushRegistration = PushRegistration(devicesContext, devicesService)
    private val lookNotifications = LookNotifications(context.applicationContext, strings)
    private val revocationsStore = RevocationsStore(scope, identityStore, RevocationsService(api))
    private val collectionKeysStore = CollectionKeysStore(friendsStore, friendKeyPinsStore, identityStore::encryptionPrivateKey)
    val collectionsService = CollectionsService(api, identityStore::seedForReading, identityStore::seedForWriting, collectionKeysStore)
    val privatePointsStore = PrivatePointsStore(collectionsService).also { points -> collectionKeysStore.onVersionChange = points::clear }
    val collectionsStore: CollectionsStore = CollectionsStore(scope, collectionsService, historyStore, strings, privatePointsStore)
    val sharingStore = SharingStore(accountScope, SharingService(api), identityStore, friendsStore, friendKeyPinsStore, collectionsStore, collectionsService, collectionKeysStore, privatePointsStore)
    val publicLinksService = PublicLinksService(api)
    val keyManagementStore = KeyManagementStore(
        scope, accountScope, KeyManagementService(api), SharingService(api), identityService, authService, passkeyService,
        identityStore, friendsStore, friendKeyPinsStore, words = { recoveryWords },
        afterReset = {
            collectionKeysStore.close()
            privatePointsStore.clearAll()
            scope.launch { bookmarksStore.refresh() }
            scope.launch { routesStore.refresh() }
            scope.launch { canvasesStore.refresh() }
            scope.launch { recentsStore.hydrate() }
            if (savedTripsStore.loaded.value) scope.launch { savedTripsStore.refresh() }
            collectionsStore.refresh()
        },
    )

    /** A page one of our notifications asked to open. */
    val incomingRoute = MutableStateFlow<app.parchment.router.Route?>(null)

    /** An App Link that arrived, waiting to be opened, and the server its public endpoint lives on. */
    val incomingLink = MutableStateFlow<PublicLinkTarget?>(null)
    @Volatile var publicLinkServer: String? = null

    fun openLink(target: PublicLinkTarget) {
        publicLinkServer = target.server
        incomingLink.value = target
    }

    val bookmarksStore = BookmarksStore(BookmarksService(api), historyStore, strings, collectionName = { id -> collectionsStore.displayName(collectionsStore.get(id)) }, sync = syncStore)
    val savedPlaces = SavedPlaces(accountScope, collectionsService, collectionsStore, bookmarksStore, privatePointsStore, historyStore, strings) { categoryPaletteStore.palette.value }
    val routesStore = RoutesStore(RoutesService(api, identityStore::seedForReading), historyStore, strings, syncStore, identityStore::seedForWriting)
    val canvasesStore = CanvasesStore(CanvasesService(api, identityStore::seedForReading, identityStore::seedForWriting), historyStore, strings, mutationQueue, connectivity, syncStore)
    val savedTripsStore = SavedTripsStore(SavedTripsService(api, identityStore::seedForReading, identityStore::seedForWriting), historyStore, strings)
    val recentsStore = RecentsStore(scope, personalBlobService, identityStore::seedForReading) { strings.t("recents.untitledPlace") }
    val authStore: AuthStore = AuthStore(
        storage, serverStore, deviceStore, authService, accountScope, userCache, sessionCache, authBootstrap, realtime, connectivity, api,
        afterPasskeySignIn = { activity, prf ->
            accountScope.current.first { it != null }
            identityStore.autoUnlockAfterSignIn(activity, prf)
        },
        beforeBootstrap = ::awaitQuickStart,
    )
    val mapEngineStore = app.parchment.stores.map.MapEngineStore(
        scope, mapStore, authStore.permissions, built = resselEngine != null,
        onGuidance = { historyStore.show(strings.t("palette.commands.chooseMapEngine.arguments.engine.values.ressel.guidance")) },
        onFailed = {
            app.parchment.components.shell.LaunchSplash.whenReleased {
                historyStore.error(strings.t("palette.commands.chooseMapEngine.arguments.engine.values.ressel.failed"))
            }
        },
    )
    /** Whether the stored settings and the last known session are in place, all without the network: the first frame waits for it. */
    val isKnown: StateFlow<Boolean> = MutableStateFlow(false).also { known ->
        scope.launch {
            withTimeoutOrNull(KNOWN_WAIT_MS) {
                storage.awaitLoaded()
                authStore.restored.first { it == serverStore.stored }
                mapEngineStore.awaitKnown()
            }
            LaunchTiming.mark("settings and session known")
            known.value = true
            mapEngineStore.engine.collect {
                lastMapEngine.save(it)
                if (it == MapEngineId.MapLibre) resselEngine?.dropAhead()
            }
        }
    }

    /** For a new screen, when the last one had the engine that opens before everything else. */
    fun openMapAhead() {
        if (lastMapEngine.engine == MapEngineId.Ressel) resselEngine?.openAhead(devicesContext, this)
    }

    /** Runs [work] now, or once the map shows when this start is with the engine that opens before everything else. */
    fun afterQuickStart(work: () -> Unit) {
        if (lastMapEngine.engine == MapEngineId.MapLibre) work() else LaunchSplash.whenReleased(work)
    }

    private suspend fun awaitQuickStart() {
        val shown = CompletableDeferred<Unit>()
        afterQuickStart { shown.complete(Unit) }
        withTimeoutOrNull(QUICK_START_WAIT_MS) { shown.await() }
    }

    private val layersService = LayersService(api)
    val integrationsStore = IntegrationsStore(identityStore::seedForReading)
    /** Feedback's last board, kept for the session as the web's shared composable keeps it. */
    var lastFeedbackBoard: String? = null
    var feedbackPortal = false
    val feedbackSubmitted = MutableStateFlow<app.parchment.components.feedback.FeedbackSubmitted?>(null)
    val osmConnect = app.parchment.services.integrations.OsmConnectService(api, integrationsStore)
    val onboardingStore = app.parchment.stores.OnboardingStore(scope, storage, authStore, serverStore, identityStore, integrationsStore, userService,
        app.parchment.services.subscription.SubscriptionService(api))
    val layersStore: LayersStore = LayersStore(storage, layersService, serverDocuments, authStore.signedIn, serverStore, integrationsStore::update, integrationsStore::settle)
    val notesStore = NotesStore(File(context.cacheDir, "notes-cache.json"), isHidden = { blocksStore.isHidden(ReportTarget.note(it)) })
    val centrePinStore = CentrePinStore()
    val osmAccount = OsmAccountService(api) { serverStore.selected.value }
    val notesService = NotesService(api, notesStore, osmAccount)
    val quickEditService = QuickEditService(api, osmAccount, placeService)
    val timelineService = TimelineService(api)
    val timelineStore = TimelineStore(
        scope, timelineService, integrationsStore::dawarichCredentials,
        onTrackerDown = { integrationsStore.markDegraded(DawarichConfig.INTEGRATION_ID) },
    )
    val placeVisitsStore = PlaceVisitsStore(timelineService, integrationsStore::dawarichCredentials)
    val locationRecorder = LocationRecorder(context.applicationContext) { deviceIdStore.current }
    val locationRecordingStore = LocationRecordingStore(
        context.applicationContext, scope, accountScope, integrationsStore, mutationQueue, locationRecorder, DawarichUploader(),
        label = { strings.t("locationRecording.sectionTitle") },
        fixture = { timelineFixture },
    )
    val streetImageryService = StreetImageryService(api)
    /** Mapillary's Graph API, with the client token the server publishes for it. */
    val mapillaryGraph = MapillaryGraph(imageHttpClient) { layersStore.integrationConfigValue(MAPILLARY, "accessToken") }
    val layerEditsStore = LayerEditsStore(layersStore, layersService, historyStore, strings) { id ->
        mapStore.update { it.copy(satelliteImagery = listOf(id) + it.satelliteImagery) }
    }
    val layerAppearanceStore = LayerAppearanceStore(storage, layersStore)
    val mapTimeStore = MapTimeStore(scope, layersStore, layerAppearanceStore)
    val placeStore = PlaceStore(scope, placeService)
    val bookingService = BookingService(api)
    val listingsService = ListingsService(api)
    val mangroveReviewService = MangroveReviewService(http)
    val mangroveStore = MangroveStore(secrets, mangroveReviewService)
    val mangroveSignIn = MangroveSignInFlow(scope)
    val categoryPaletteStore: CategoryPaletteStore = CategoryPaletteStore(scope, placeService, serverDocuments, serverStore)
    val placeTypeLabelsStore = PlaceTypeLabelsStore(scope, PlaceTypesService(api), serverDocuments, serverStore)
    val whatFreeWords = WhatFreeWordsService(context.assets)
    val mapContextMenuStore = MapContextMenuStore(scope, placeService::reverseGeocode, whatFreeWords::words)
    val isochroneService = IsochroneService(api)
    val isochroneStore = IsochroneStore(scope, isochroneService::bands)
    val keyShortcuts = app.parchment.services.system.KeyShortcuts()
    val commandStore = app.parchment.stores.command.CommandStore(storage)
    val geoUrlImport = app.parchment.services.library.GeoUrlImportService(http)
    val mapToolsStore = MapToolsStore(onLeaveIsochrone = isochroneStore::clear)
    val searchService = SearchService(api, offlineEngine, whatFreeWords::coordinates)
    val categoryStore = CategoryStore(scope, searchService, serverDocuments, serverStore)
    val searchStore = SearchStore(
        scope,
        searchService,
        t = strings,
        userLocation = { lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) } },
        record = { route, brand ->
            committedSearchEntry(route, route.categoryId?.let(categoryStore.categories.value::get), brand?.logoUrl)?.let { entry ->
                // A search opened at launch can run before the signed-in account has opened.
                scope.launch {
                    withTimeoutOrNull(ACCOUNT_OPEN_WAIT_MS) { accountScope.current.first { it != null } } ?: return@launch
                    recentsStore.recordCommitted(entry)
                }
            }
        },
        offerAsk = { askStore.state.value.isOffered && askPreferencesStore.preferences.value.suggest },
    ).also { search ->
        placeStore.seedLookup = { id -> search.state.value.results.firstOrNull { it.id == id } ?: savedPlaceSeedFor(id) }
        placeStore.offlinePlace = offlineEngine::placeFor
        placeStore.isOffline = { connectivity.isOffline }
        connectivity.onReconnected { scope.launch { placeStore.reconnected() } }
    }
    val portolanStore = PortolanStore(scope, PortolanService(api), serverStore.selected)
    val transitAlertsStore = TransitAlertsStore(scope, TransitAlertsService(api)::alerts)
    val transitRoutesService = TransitRoutesService(api)
    val transitVehiclesService = TransitVehiclesService(api)
    val transitDeparturesService = TransitDeparturesService(api)
    val navigationPreferencesStore = NavigationPreferencesStore(storage)
    val routingEnginesStore = RoutingEnginesStore(RoutingEnginesService(api))
    val speechService = SpeechService(context, api, scope)
    val rerouteService = RerouteService(api, offlineEngine, strings)
    val routeSearchService = RouteSearchService(api, searchService)
    /** Debug builds: guidance gives rich guidance without `premium:navigation`. */
    var forceRichGuidance = false
    val compassService = CompassService(context)
    private val guidanceDevice = AndroidGuidanceDevice(context, speechService, rerouteService, appStore, compassService, CorridorService(api))
    private val transitGuidanceService = TransitGuidanceService(api, transitDeparturesService, rerouteService)
    private val premiumNavigation = { forceRichGuidance || PermissionId.PREMIUM_NAVIGATION.id in authStore.permissions.value }
    val guidanceStore = GuidanceStore(
        scope, guidanceDevice, navigationPreferencesStore, strings, transitGuidanceService,
        premium = premiumNavigation,
        home = { bookmarksStore.bookmarks.value.firstOrNull { it.frequentType == "home" }?.let { Coordinates(it.lat, it.lng) } },
        rememberFreeMode = { storage.set(FREE_ROAM_MODE, it.id) },
        tripStarted = { trip, segments -> TripMemoryRecorder.record(context, scope, widgetStore, trip, segments) },
    ).also { store ->
        if (BuildConfig.DEBUG) RideTraceFiles(context).let { files -> store.transit.traces = files::open }
    }
    /** The free-roam mode last started, which My location offers first. */
    val freeRoamMode: StateFlow<FreeMode> = storage.state(FREE_ROAM_MODE) { id -> FreeMode.entries.find { it.id == id } ?: FreeMode.Driving }
    /** The traveller's facing each frame, from the route, the course and the compass. */
    val facingService = FacingService(guidanceStore, compassService).also { facing ->
        scope.launch { guidanceStore.state.map { it.isActive }.distinctUntilChanged().collect(facing::guiding) }
    }
    /** The map along the road ahead, fetched into the engine's cache while guidance runs (21f). */
    val routePrefetch = RoutePrefetchService(context, scope, http, connectivity) {
        val inputs = offlineMapSources.inputs(serverStore.selected.value, mapStore.settings.value.variant(dark = false), layersStore.library.value)
        inputs?.styleSources?.values.orEmpty().mapNotNull(LayerOptions::offlineSource)
            .filter { it.kind != OfflineSourceKind.RasterDem || mapStore.settings.value.terrain3d }
    }.also { prefetch ->
        var guided: NavRoute? = null
        scope.launch {
            guidanceStore.state.collect { state ->
                val route = state.route
                if (route !== guided) prefetch.stop().also { guided = route }
                val puck = state.progress?.puck ?: return@collect
                if (route == null || state.status == GuidanceStatus.Arrived || state.status == GuidanceStatus.Away) return@collect
                prefetch.update(route, puck.s, travelModeAt(route, puck.s))
            }
        }
    }
    private val dockService = DockService(api)
    private var dockSource: DockSource = dockService

    /** Debug builds: the first bike share station watched fills up, as `--es dock-scenario fill` asks. */
    fun fillWatchedDock() {
        dockSource = FillingDockSource(dockService)
    }

    val dockWatch = DockWatchSession(scope, guidanceStore, source = { dockSource }, premium = premiumNavigation)

    /** A car screen shows Parchment (14h): the phone's map holds 30 fps and drops a render tier. */
    val carConnected = MutableStateFlow(false)

    /** Android Auto ended guidance for another app's; the phone says so once, next time it's open. */
    val carStoppedForOther = MutableStateFlow(false)

    /** Driving plans for the car screen, apart from the phone's Directions (14h). */
    val carPlanner by lazy { CarPlanner(context.applicationContext, this) }

    /** Debug builds: guidance drives its route at [speedMps] instead of following the device. */
    fun simulateGuidance(speedMps: Double, script: SimulationScript? = null) {
        guidanceDevice.simulation = SimulatedLocation(scope, speedMps, script) { guidanceStore.state.value.route?.points }
    }

    /** Ends a car test drive's simulation when its car session goes. */
    fun stopSimulatingGuidance() {
        guidanceDevice.simulation = null
    }

    /** Debug builds: stages [kind]'s transit state on the next guided trip, as `--es transit-scenario` asks. */
    fun stageTransit(kind: TransitScenarioKind) {
        guidanceStore.transit.scenario = TransitScenarios(kind, api, transitDeparturesService, rerouteService)
        if (kind == TransitScenarioKind.Itinerary) scope.launch {
            guidanceStore.state.first { it.progress != null }
            delay(SCENARIO_ITINERARY_DELAY_MS)
            guidanceStore.transit.lookForEarlierPlan()
        }
    }

    /** Counts taps on the guidance notification, which open `/navigate`. */
    val guidanceOpenRequests = MutableStateFlow(0)
    val routePreviewStore = RoutePreviewStore()
    val guidancePermissionStore = GuidancePermissionStore(storage)
    val backgroundPermissionStore = app.parchment.stores.locationhistory.BackgroundPermissionStore(storage)

    /** A guidance session the process lost, younger than [GUIDANCE_RESUME_MS], that a relaunch offers to continue. */
    fun resumableGuidance(): GuidanceSnapshot? = guidanceDevice.readSnapshot()?.takeIf { System.currentTimeMillis() - it.startedAt < GUIDANCE_RESUME_MS }

    fun discardResumableGuidance() = guidanceDevice.saveSnapshot(null)

    val directionsService = DirectionsService(api, offlineEngine)
    val routeSnapping = app.parchment.services.directions.RouteSnappingService(directionsService)
    val routeBuilderStore = app.parchment.stores.library.RouteBuilderStore(scope, routeSnapping, placeService::reverseGeocode,
        { app.parchment.lib.search.getSearchResultName(it) }, routesStore)
    val routeInsightsStore = app.parchment.stores.library.RouteInsightsStore()
    val layerPreviewStore = app.parchment.stores.library.LayerPreviewStore(scope, app.parchment.services.layers.LayerBoundsService(http))
    val directionsStore = DirectionsStore(
        scope,
        directionsService,
        placeService,
        storage,
        navigationPreferencesStore,
        t = strings,
        userLocation = { lastKnownLocation(context) },
        curateTrips = portolanStore::withCuratedTripColors,
        availableVehicles = { Vehicles.located(vehiclesStore.activeVehicles) },
        isOffline = { connectivity.isOffline },
        compass = { compassService.reading.value },
    )
    val offlineStore = OfflineStore(
        scope, OfflineRegionRepository { deviceDatabase.offlineRegions() }, offlinePacks, offlineFiles, offlineGlyphs, offlineMapSources, offlineEngine,
        api, connectivity, serverStore.selected,
        object : OfflinePlatform {
            override val pixelRatio = context.resources.displayMetrics.density
            override fun startBackground(area: String, replace: Boolean) = OfflineDownloadWorker.enqueue(context, area, replace)
            override fun stopBackground(area: String) = OfflineDownloadWorker.cancel(context, area)
            override fun isBundled(path: String) = basemapStyleService.find(path) != null
        },
        awaitSettings = storage::awaitLoaded,
    )
    /** Debug builds: a guidance card shown in picture-in-picture without a route (`notification-fixture pip-…`). */
    val pipPreview = MutableStateFlow<app.parchment.services.guidance.GuidanceNotificationContent?>(null)
        /** A search shortcut asked for the search field. */
    val searchRequested = MutableStateFlow(false)
    val platformSnapshot = PlatformSnapshotStore(context.applicationContext, scope) { strings.t(it) }
    val widgetStore = WidgetStore(context.applicationContext)
    private val systemSearch = SystemSearchIndex(context.applicationContext, strings)
    val mapLinks = MapLinkService(api)
    val sharedPlaces = SharedPlaceService(mapLinks, placeService) { serverStore.selected.value }
    val widgetSurfaces: WidgetSurfaces = GlanceWidgetSurfaces(context.applicationContext)
    val watchLink by lazy { app.parchment.services.watch.WatchLinkService(context.applicationContext, this, scope) }
    val watchKeys by lazy { app.parchment.services.watch.WatchKeySync(context.applicationContext, this, scope) }
    val arrivalShare by lazy { app.parchment.stores.friends.ArrivalShareStore(locationSharingStore, friendsStore) }

    private val preferencesService = PreferencesService(api)
    val askStore = AskStore()
    val askPreferencesStore: AskPreferencesStore = AskPreferencesStore(preferencesService) { askService.loadAccess(fresh = true) }
    val askHistoryStore = AskHistoryStore(scope, personalBlobService, identityStore::seedForReading, recentsStore, { askPreferencesStore.preferences.value })
    val askService: AskService = AskService(scope, askStore, askHistoryStore, directionsStore, routesStore, canvasesStore, strings, AskStream(api))
    val openRouterConnect = OpenRouterConnectService(
        api, http, context.getSharedPreferences("openrouter-connect", Context.MODE_PRIVATE), askStore, askService,
    )
    val appPreferences = AppPreferences(
        scope, preferencesService, authStore, themeStore, mapStore, appStore, layerAppearanceStore, identityStore,
        DeviceOnlyStore(storage), { basemapStyleService.styleNames.keys },
    ) { askPreferencesStore.adopt(it["ask"]) }

    init {
        app.parchment.lib.layers.StyleCatalogue.read = { context.assets.open("style-spec-catalogue.json").bufferedReader().use { it.readText() } }
        storage.update(::removeLegacyCaches)
        api.reachability = connectivity
        connectivity.register(context)
        accountScope.register(historyStore, integrationsStore, mangroveStore, layersStore, timelineStore, placeVisitsStore, placeService, portolanStore, transitAlertsStore, mutationQueue, identityStore, friendsStore, friendKeyPinsStore, collectionKeysStore, privatePointsStore, collectionsStore, bookmarksStore, recentsStore, routesStore, savedTripsStore, canvasesStore, locationRecordingStore, revocationsStore, friendLocationsStore, locationSharingStore, devicesStore, vehiclesStore, askHistoryStore, blocksStore)
        mutationRegistry.register(LocationRecordingStore.UPLOAD_TYPE, locationRecordingStore.uploadHandler)
        registerLibraryMutations(mutationRegistry, bookmarksStore, canvasesStore, routesStore)
        RealtimeBootstrap.register(realtimeEvents, listOf(
            IntegrationsRealtime(layersStore, scope),
            CollectionsRealtime(collectionsStore, bookmarksStore, scope),
            EncryptedPointsRealtime(collectionsStore, privatePointsStore, scope),
            BookmarksRealtime(bookmarksStore),
            PreferencesRealtime(preferencesService.origin, appPreferences::adoptPushed, appPreferences::refetch),
            revocationsStore,
            friendsStore,
            friendLocationsStore,
            locationSharingStore,
            devicesStore,
        ))
        wireDevices()
        scope.launch {
            // The bootstrap ran with cached permissions; a fresh grant of library:read loads what it skipped.
            authStore.permissions.map { LIBRARY_READ in it }.distinctUntilChanged().drop(1).collect { granted ->
                if (granted && accountScope.current.value != null) {
                    launch { bookmarksStore.refresh() }
                    launch { collectionsStore.refresh() }
                    launch { recentsStore.hydrate() }
                }
            }
        }
        scope.launch {
            identityStore.state.map { it.status == IdentityStatus.Ready }.distinctUntilChanged().drop(1).collect { ready ->
                if (ready && LIBRARY_READ in authStore.permissions.value) {
                    launch { recentsStore.hydrate() }
                    launch { routesStore.refresh() }
                    launch { canvasesStore.refresh() }
                    if (savedTripsStore.loaded.value) launch { savedTripsStore.refresh() }
                    collectionsStore.refresh()
                }
            }
        }
        scope.launch {
            // Access is the account's: signing out or switching drops it, and the next dashboard or place loads it again.
            authStore.me.map { it?.id }.distinctUntilChanged().drop(1).collect { askService.signedOut() }
        }
        platformSnapshot.onChange = { snapshot ->
            if (!snapshot.signedIn) {
                widgetStore.clear()
                PlatformShortcuts.clear(context)
                scope.launch { systemSearch.clear() }
            }
            PlatformShortcuts.publish(context, snapshot, strings)
            DirectionsHomeTile.refresh(context)
            scope.launch {
                widgetSurfaces.redraw()
                WidgetRefreshWorker.schedule(context)
            }
        }
        platformSnapshot.start(authStore.signedIn, bookmarksStore.loaded, bookmarksStore.bookmarks)
        PlatformShortcuts.publish(context, platformSnapshot.snapshot.value, strings)
        scope.launch {
            combine(platformSnapshot.snapshot, collectionsStore.collections, bookmarksStore.bookmarks) { snapshot, collections, bookmarks ->
                if (snapshot.signedIn) shareCollections(collections, bookmarks).map { it.id to collectionsStore.displayName(it) } else emptyList()
            }.debounce(SHARE_TARGETS_DEBOUNCE_MS).distinctUntilChanged().collect { PlatformShortcuts.publishShareTargets(context, it) }
        }
        scope.launch {
            combine(platformSnapshot.snapshot, collectionsStore.collections, routesStore.routes, canvasesStore.canvases, recentsStore.searches.entries, ::systemSearchEntries)
                .debounce(SHARE_TARGETS_DEBOUNCE_MS).distinctUntilChanged().collect { systemSearch.replace(it) }
        }
        authBootstrap.observe(ProcessLifecycleOwner.get().lifecycle)
        authBootstrap.onForeground(guidanceStore::foregrounded)
        authBootstrap.onBackground(guidanceStore::backgrounded)
        authBootstrap.onForeground(appPreferences::foregrounded)
        authBootstrap.onForeground(::refetchListsWithoutEvents)
        authBootstrap.onForeground(locationRecordingStore::reapply)
        authBootstrap.onForeground(locationSharingStore::foregrounded)
        authBootstrap.onForeground(offlineStore::foreground)
        authBootstrap.onForeground { scope.launch { if (widgetSurfaces.any()) WidgetRefreshWorker.refreshNow(context) } }
        authBootstrap.onBackground(locationSharingStore::backgrounded)
        authBootstrap.onBackground { scope.launch { recentsStore.flush() } }
        scope.launch {
            awaitQuickStart()
            watchLink.start()
            // Opened here, off the main thread, so it re-plans work the system dropped even when nothing asks for it.
            withContext(Dispatchers.IO) { WorkManager.getInstance(context) }
        }
    }

    /** 20h: the primary gates sharing, requests are answered, and every launch registers this device and its push token. */
    private fun wireDevices() {
        locationSharingStore.isPrimary = { devicesStore.isThisPrimary }
        locationSharingStore.requestNotifications = { NotificationManagerCompat.from(devicesContext).areNotificationsEnabled() }
        locationSharingStore.broadcaster.onNotPrimary = devicesStore::refusedNotPrimary
        locationSharingStore.broadcaster.onSent = { location, still -> devicesStore.report(location, still) }
        locationSharingStore.broadcaster.pushRoute = { devicesStore.pushRoute.value }
        devicesStore.onPrimaryChanged = locationSharingStore::primaryChanged
        devicesStore.onBecamePrimary = { locationSharingStore.becamePrimary() }
        devicesStore.onRequested = { id -> scope.launch { locationRequestAnswerer.answer(id) } }
        friendsStore.onOnRequest = friendLocationsStore::remove
        authStore.beforeSignOut = devicesStore::signOut
        scope.launch {
            accountScope.current.map { it?.server }.distinctUntilChanged().collect { if (it != null) refreshPush() }
        }
        authBootstrap.onForeground { scope.launch { devicesStore.reportNow() } }
        authBootstrap.onForeground { scope.launch { refreshPush() } }
        authBootstrap.onBackground { scope.launch { devicesStore.reportNow() } }
    }

    fun showError(error: Throwable) = historyStore.error(errorMessage(error, devicesContext.resources))


    /** Re-sends the FCM token and its `locate` capability; the relaxed cadence follows it. */
    suspend fun refreshPush() {
        val server = accountScope.current.value?.server ?: return
        devicesStore.setPushRoute(pushRegistration.refresh(server) && devicesStore.push.value.android)
    }

    /** A `look` message: names the friend who checked, when the request still resolves. */
    suspend fun showLook(requestId: String) {
        val account = accountScope.current.value ?: return
        val viewer = runCatching { devicesService.resolveRequest(account.server, requestId) }.getOrNull()?.viewers?.firstOrNull()
        val name = viewer?.let { handle -> friendsStore.friends.value.firstOrNull { Handle.same(it.friendHandle, handle) }?.friendName }
        lookNotifications.show(viewer ?: return, name, account.account.userId)
    }

    /** 13a's foreground refetch for the lists the server sends no events for. Trips only once they've been shown. */
    private fun refetchListsWithoutEvents() {
        if (accountScope.current.value == null) return
        scope.launch { vehiclesStore.refresh() }
        if (LIBRARY_READ !in authStore.permissions.value) return
        scope.launch { routesStore.refresh() }
        scope.launch { canvasesStore.refresh() }
        scope.launch { layersStore.refreshSignedIn() }
        if (savedTripsStore.loaded.value) scope.launch { savedTripsStore.refresh() }
    }

    /** The debug launch arguments 13a defines, applied before the first account opens. */
    fun applyDebugLaunch(realtimeLog: Boolean, throwingHandler: Boolean, debugMutations: Boolean) {
        this.realtimeLog = realtimeLog
        if (throwingHandler) realtimeEvents.register(ThrowingRealtimeOwner.owner, ThrowingRealtimeOwner.handlers(), first = true)
        mutationRegistry.register(CanvasesStore.SAVE_BODY, canvasesStore.saveBodyHandler)
        if (debugMutations) mutationRegistry.register(DebugEchoMutation.TYPE, DebugEchoMutation(api) { accountScope.current.value?.server })
    }

    /** Queues one `debug:echo` once an account is open, for the queue's acceptance checks. */
    fun enqueueDebugEcho(label: String) {
        scope.launch {
            accountScope.current.first { it != null }
            val payload = buildJsonObject {
                put("label", label)
                put("at", System.currentTimeMillis())
            }
            mutationQueue.enqueue(DebugEchoMutation.TYPE, payload, label)
        }
    }

    /** 10's seed list after search results: a bookmark or private point whose external ids give the place id (13c), then a recent (13d). */
    private fun savedPlaceSeedFor(id: String): Place? {
        val saved = bookmarksStore.bookmarks.value.firstOrNull { savedPlaceId(it.externalIds) == id }
            ?: privatePointsStore.points.value.values.flatten().firstOrNull { savedPlaceId(it.externalIds) == id }?.let { pointAsBookmark(it, "") }
        if (saved != null) return bookmarkSeed(saved)
        val recent = recentsStore.places.entries.value.lastOrNull { it.id == id } ?: return null
        val lat = recent.lat ?: return null
        val lng = recent.lng ?: return null
        return savedPlaceSeed(deriveExternalIds(recent.id), recent.title, null, lat, lng, recent.icon ?: "MapPin", recent.iconPack ?: "lucide")?.copy(id = id)
    }

    /** Any HTTP answer from the selected server, even an error status, means it's reachable. */
    private suspend fun probeServer(): Boolean = try {
        api.request("GET", "/", timeoutMs = ConnectivityService.PROBE_TIMEOUT_MS, allowOffline = true)
        true
    } catch (_: ApiException) {
        true
    }

    private companion object {
        const val REALTIME_TAG = "Realtime"
        const val CONNECTIVITY_TAG = "Connectivity"
        const val LIBRARY_READ = "library:read"
        const val SOCIAL_READ = "social:read"
        const val ACCOUNT_OPEN_WAIT_MS = 15_000L
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer is provided by MainActivity")
}

@Composable
fun ProvideAppContainer(container: AppContainer, content: @Composable () -> Unit) {
    val saver by container.powerStore.saver.collectAsStateWithLifecycle()
    CompositionLocalProvider(LocalAppContainer provides container, LocalPowerSaver provides saver, content = content)
}
