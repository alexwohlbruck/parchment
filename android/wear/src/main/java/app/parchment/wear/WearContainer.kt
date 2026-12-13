package app.parchment.wear

import android.app.KeyguardManager
import android.content.Context
import app.parchment.lib.watch.WatchKeyVault
import app.parchment.lib.watch.WatchKeyWipe
import app.parchment.lib.watch.WatchLinkKey
import app.parchment.lib.watch.WatchSecrets
import app.parchment.wear.lib.library.PrivateData
import app.parchment.wear.stores.WatchKeysStore
import app.parchment.wear.stores.guidance.ArrivalRelay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.watch.WatchCommand
import app.parchment.services.storage.KeystoreCipher
import app.parchment.services.storage.SecureStore
import app.parchment.services.storage.SharedPreferencesStorage
import app.parchment.wear.services.auth.WatchAuthService
import app.parchment.wear.services.directions.WatchDirectionsService
import app.parchment.wear.services.guidance.HapticPlayer
import app.parchment.wear.services.link.PhoneLink
import app.parchment.wear.services.location.WatchLocation
import app.parchment.types.Coordinates
import app.parchment.wear.services.device.DeviceConditions
import app.parchment.wear.services.map.OfflineTiles
import app.parchment.wear.services.map.RouteCorridor
import app.parchment.wear.services.map.TileDiskCache
import app.parchment.wear.services.offline.OfflineAreasService
import app.parchment.wear.services.offline.OfflineDownloads
import app.parchment.wear.services.offline.PackClient
import app.parchment.wear.services.offline.PackDownloadWorker
import app.parchment.wear.stores.OfflineStore
import app.parchment.wear.services.map.TileLoader
import app.parchment.wear.services.map.TileSource
import app.parchment.wear.stores.SessionStore
import app.parchment.wear.stores.WatchStore
import app.parchment.wear.lib.i18n.translate
import app.parchment.wear.services.glance.GlanceRefresh
import app.parchment.wear.services.library.WatchLibraryService
import app.parchment.wear.services.push.WatchPushService
import app.parchment.wear.services.ongoing.OngoingSurfaces
import app.parchment.wear.services.place.WatchPlaceService
import app.parchment.wear.services.search.WatchSearchService
import app.parchment.wear.services.transit.WatchTransitService
import app.parchment.wear.stores.GlanceStore
import app.parchment.wear.stores.ImageStore
import app.parchment.wear.services.guidance.WatchGuide
import app.parchment.wear.services.guidance.WatchGuideDevice
import app.parchment.wear.services.guidance.WatchSpeech
import app.parchment.wear.services.location.GuidanceLocation
import app.parchment.wear.stores.guidance.GuidanceSettings
import app.parchment.wear.stores.guidance.WatchGuidanceSession
import android.hardware.SensorManager
import app.parchment.lib.directions.canonicalMode
import app.parchment.lib.outdoors.WatchMapStyle
import app.parchment.wear.services.outdoors.BacktrackService
import app.parchment.wear.stores.outdoors.BacktrackStore
import app.parchment.wear.stores.outdoors.MarkedLocationsStore
import app.parchment.wear.stores.outdoors.OutdoorsStore
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.tasks.await
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.dropWhile
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The watch app's singletons. */
class WearContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val sealed = SecureStore(SharedPreferencesStorage(context.getSharedPreferences("watch", Context.MODE_PRIVATE)), KeystoreCipher(KEY_ALIAS))
    val sessions = SessionStore(sealed)
    val store = WatchStore(sealed)

    private val defaultServer = if (BuildConfig.DEBUG) ServerPreset.Development.url else ServerPreset.Production.url
    /** Where a signed-out watch signs in: production, unless a debug launch names a test server (`--es server`). */
    @Volatile var signInServer: String = defaultServer
    private val prefs = context.getSharedPreferences("watch-install", Context.MODE_PRIVATE)
    val api = ApiClient(defaultServer, "Parchment/${BuildConfig.VERSION_NAME} (Wear OS)", sessions::token)
    val phone = PhoneLink(context, scope)
    val directions = WatchDirectionsService(api)
    val transit = WatchTransitService(api)
    val search = WatchSearchService(api)
    val places = WatchPlaceService(api)
    val location = WatchLocation(context)
    val haptics = HapticPlayer(context)
    val images = ImageStore(File(context.filesDir, "images"))

    /** Where map tiles come from: the API, unless a debug launch points at a test tile server (`--es tile-server`). */
    @Volatile var tileServer: String? = null
    val conditions = DeviceConditions(context)
    private val offlineRoot = File(context.filesDir, "offline")
    val offlineTiles = OfflineTiles(offlineRoot)
    private val tileSource = TileSource({ tileServer ?: api.baseUrl }, sessions::token)
    private val tileCache = TileDiskCache(File(context.cacheDir, "tiles"))
    val tiles = TileLoader(tileSource, tileCache, scope, offlineTiles, File(offlineRoot, "manifest.json"))
    val corridor = RouteCorridor(tiles, tileSource, offlineTiles, tileCache, conditions, scope)
    val offline = OfflineStore(sealed)
    val outdoors = OutdoorsStore(
        context.getSharedPreferences("outdoors", Context.MODE_PRIVATE), context.getSystemService(SensorManager::class.java),
    ) { runCatching { LocationServices.getFusedLocationProviderClient(context).lastLocation.await() }.getOrNull() }
    val marked = MarkedLocationsStore(sealed, phone)
    val backtrack = BacktrackStore(context, sealed)
    val glance = GlanceStore(sealed)
    val ongoing = OngoingSurfaces(context)
    val translate = context.translate()
    private val speech = WatchSpeech(context)
    val guide = WatchGuide(
        context, scope,
        WatchGuidanceSession(
            scope,
            WatchGuideDevice(GuidanceLocation(context), speech, haptics, directions, transit) { store.context.value?.settings?.haptics ?: true },
            translate,
            metric = { store.context.value?.settings?.metric ?: true },
            clock = { DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it)) },
        ),
        GuidanceSettings(context.getSharedPreferences("guidance", Context.MODE_PRIVATE)),
        store, phone, speech,
    )
    val library = WatchLibraryService(api, store, translate)
    val offlineAreas = OfflineAreasService(context, api, offline, offlineTiles, translate)
    val offlineDownloads = OfflineDownloads(offline, offlineTiles, PackClient({ tileServer ?: api.baseUrl }, sessions::token), tiles::loadManifest)
    val glanceRefresh = GlanceRefresh(context, store, glance, location, transit, directions, library, translate)
    private val push = WatchPushService(context, api, BuildConfig.VERSION_NAME)
    private val keyguard = context.getSystemService(KeyguardManager::class.java)
    /** Keys are kept only behind a secure lock screen (31m). */
    fun canKeepSecrets(): Boolean = keyguard?.isDeviceSecure == true
    private val keySecrets = object : WatchSecrets {
        override fun read(key: String) = sealed.read(key)
        override fun write(key: String, value: String) = sealed.write(key, value)
        override fun remove(key: String) = sealed.remove(key)
    }
    val keys: WatchKeysStore = WatchKeysStore(
        WatchKeyVault(keySecrets, ::canKeepSecrets), api, { sessions.session.value != null }, { auth.deviceId }, ::announceLinkKey,
    )
    val arrival = ArrivalRelay(phone)
    val auth = WatchAuthService(api, sessions, store, phone, { signInServer }, BuildConfig.VERSION_NAME, ::installId) {
        scope.launch { keys.wipe(WatchKeyWipe.signedOut) }
        arrival.wipe()
        guide.session.stop()
        images.clear()
        tiles.wipe()
        corridor.clear()
        PackDownloadWorker.cancel(context)
        offline.clear()
        offlineTiles.clear()
        marked.clear()
        backtrack.clear()
        glance.clear()
        ongoing.guidance(null)
        ongoing.stopCountdown()
    }

    init {
        sessions.session.value?.let { api.baseUrl = it.server }
        scope.launch { sessions.session.collect { session -> session?.let { api.baseUrl = it.server } } }
        api.onUnauthorized = { scope.launch { unauthorized() } }
        phone.onPhoneGone = { keys.wipe(WatchKeyWipe.unpaired) }
        phone.start()
        guide.start()
        scope.launch { phone.localNodeId.first { it != null }.let { announceLinkKey() } }
        scope.launch {
            combine(keys.friends, keys.collections, keys.recents) { friends, collections, recents ->
                PrivateData(friends, collections.filter { it.sharedBy == null }.flatMap { it.places }, recents)
            }.collect(store::setPrivate)
        }
        backtrack.expire()
        if (backtrack.isRecording) BacktrackService.start(context)
        scope.launch {
            phone.phone.map { it != null }.distinctUntilChanged().collect { reachable ->
                if (reachable) {
                    marked.flush()
                    arrival.flush()
                }
            }
        }
        scope.launch {
            combine(guide.session.state, store.guidance) { local, received -> local?.state ?: received?.state }
                .distinctUntilChanged().collect { arrival.guidanceChanged(it) }
        }
        scope.launch {
            guide.session.state.map { it != null && !it.retrace }.distinctUntilChanged().collect { guiding ->
                outdoors.setTripStyle(if (guiding) guide.session.tripStyle else null)
                if (guiding && canonicalMode(guide.session.mode) == "walking" && outdoors.style.value == WatchMapStyle.outdoors && !backtrack.isRecording) {
                    startBacktrack(context)
                }
            }
        }
        scope.launch { offline.areas.collect(offlineTiles::use) }
        scope.launch {
            offline.areas.map { it.isNotEmpty() }.distinctUntilChanged().dropWhile { !it }.collect { any -> PackDownloadWorker.keepFresh(context, any) }
        }
        scope.launch {
            store.phone.map { it?.offlineAreas }.distinctUntilChanged().collect { areas ->
                if (areas == null || sessions.session.value == null) return@collect
                val manifest = tiles.loadManifest() ?: return@collect
                offlineAreas.syncFromPhone(areas, tiles.style?.first ?: manifest.variant(dark = true), tiles.style?.second ?: manifest.scales.max())
            }
        }
        // The corridor follows the trip the watch guides, and goes when it ends.
        scope.launch {
            guide.session.state.map { local -> local?.route?.route?.map { Coordinates(it[1], it[0]) } }.distinctUntilChanged().collect { line ->
                if (line.isNullOrEmpty()) corridor.clear() else corridor.prefetch(line)
            }
        }
        scope.launch {
            // Signed out with a phone in reach: ask it once, so a paired watch signs itself in with no tap.
            phone.phone.map { it != null }.distinctUntilChanged().collect { reachable ->
                if (reachable && sessions.session.value == null) auth.requestFromPhone()
            }
        }
        scope.launch {
            sessions.session.map { it != null }.distinctUntilChanged().drop(1).collect { signedIn ->
                if (signedIn) phone.send(WatchCommand.RefreshContext)
            }
        }
        // Signed in by any route: the watch's own data and push token, no phone needed (31j).
        scope.launch {
            sessions.session.map { it?.token }.distinctUntilChanged().collect { token ->
                if (token != null) {
                    launch { library.refresh() }
                    launch {
                        keys.signedIn()
                        keys.refreshLibrary()
                    }
                    registerPush()
                }
            }
        }
    }

    /** Puts this watch's link key for the phone; none without a screen lock, so no keys are sent. */
    private suspend fun announceLinkKey() {
        val key = keys.linkPublicKey ?: return
        phone.putLinkKey(WatchLinkKey(auth.deviceId, key))
    }

    /** *Record my path*: the recording and the foreground service that keeps it going. */
    fun startBacktrack(context: Context) {
        backtrack.start()
        BacktrackService.start(context)
    }

    suspend fun registerPush() {
        val session = sessions.session.value ?: return
        push.register(session.server, auth.deviceId)
    }

    /** A random id kept for this install, for a watch whose Data Layer node isn't known. */
    private fun installId(): String = prefs.getString(INSTALL_ID, null) ?: UUID.randomUUID().toString().also { prefs.edit().putString(INSTALL_ID, it).apply() }

    /** A 401: wipe and show signed-out, then try the phone once. */
    private suspend fun unauthorized() {
        auth.wipe()
        auth.requestFromPhone()
    }

    private companion object {
        const val KEY_ALIAS = "parchment-watch"
        const val INSTALL_ID = "install-id"
    }
}
