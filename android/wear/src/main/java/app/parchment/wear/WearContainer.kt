package app.parchment.wear

import android.content.Context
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
import app.parchment.wear.services.map.TileDiskCache
import app.parchment.wear.services.map.TileLoader
import app.parchment.wear.services.map.TileSource
import app.parchment.wear.stores.SessionStore
import app.parchment.wear.stores.WatchStore
import app.parchment.wear.lib.i18n.translate
import app.parchment.wear.services.glance.GlanceRefresh
import app.parchment.wear.services.ongoing.OngoingSurfaces
import app.parchment.wear.services.search.WatchSearchService
import app.parchment.wear.services.transit.WatchTransitService
import app.parchment.wear.stores.GlanceStore
import app.parchment.wear.stores.ImageStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** The watch app's singletons. */
class WearContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val sealed = SecureStore(SharedPreferencesStorage(context.getSharedPreferences("watch", Context.MODE_PRIVATE)), KeystoreCipher(KEY_ALIAS))
    val sessions = SessionStore(sealed)
    val store = WatchStore(sealed)

    private val defaultServer = if (BuildConfig.DEBUG) ServerPreset.Development.url else ServerPreset.Production.url
    val api = ApiClient(defaultServer, "Parchment/${BuildConfig.VERSION_NAME} (Wear OS)", sessions::token)
    val phone = PhoneLink(context, scope)
    val directions = WatchDirectionsService(api)
    val transit = WatchTransitService(api)
    val search = WatchSearchService(api)
    val location = WatchLocation(context)
    val haptics = HapticPlayer(context)
    val images = ImageStore(File(context.filesDir, "images"))

    /** Where map tiles come from: the API, unless a debug launch points at a test tile server (`--es tile-server`). */
    @Volatile var tileServer: String? = null
    val tiles = TileLoader(TileSource({ tileServer ?: api.baseUrl }, sessions::token), TileDiskCache(File(context.cacheDir, "tiles")), scope)
    val glance = GlanceStore(sealed)
    val ongoing = OngoingSurfaces(context)
    val translate = context.translate()
    val glanceRefresh = GlanceRefresh(context, store, glance, location, transit, directions, translate)
    val auth = WatchAuthService(api, sessions, store, phone, defaultServer, BuildConfig.VERSION_NAME) {
        images.clear()
        tiles.wipe()
        glance.clear()
        ongoing.guidance(null)
        ongoing.stopCountdown()
    }

    init {
        sessions.session.value?.let { api.baseUrl = it.server }
        scope.launch { sessions.session.collect { session -> session?.let { api.baseUrl = it.server } } }
        api.onUnauthorized = { scope.launch { unauthorized() } }
        phone.start()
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
    }

    /** A 401: wipe and show signed-out, then try the phone once. */
    private suspend fun unauthorized() {
        auth.wipe()
        auth.requestFromPhone()
    }

    private companion object {
        const val KEY_ALIAS = "parchment-watch"
    }
}
