package app.parchment

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.datastore.preferences.preferencesDataStore
import app.parchment.lib.AppInfo
import app.parchment.lib.api.ApiClient
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.geo.GriddedCity
import app.parchment.lib.geo.parseGriddedCities
import app.parchment.lib.platform.DeviceStore
import app.parchment.lib.settings.SettingsIndex
import app.parchment.lib.settings.SettingsIndexPage
import app.parchment.lib.platform.KeystoreCipher
import app.parchment.lib.platform.SharedPreferencesStorage
import app.parchment.services.auth.AuthService
import app.parchment.services.auth.PasskeyService
import app.parchment.services.layers.LayersService
import app.parchment.services.map.BasemapStyleService
import app.parchment.services.map.BundledWebFiles
import app.parchment.services.map.DayNightImages
import app.parchment.services.map.LocalWebFileInterceptor
import app.parchment.services.map.StyleCache
import app.parchment.services.place.PlaceService
import app.parchment.services.place.WhatFreeWordsService
import app.parchment.services.system.HealthService
import app.parchment.services.user.UserService
import app.parchment.stores.AppStore
import app.parchment.stores.AuthStore
import app.parchment.stores.DeviceIdStore
import app.parchment.stores.LayerAppearanceStore
import app.parchment.stores.LayersStore
import app.parchment.stores.MapStore
import app.parchment.stores.MapTimeStore
import app.parchment.stores.PreferenceStorage
import app.parchment.stores.ServerStore
import app.parchment.stores.ThemeStore
import app.parchment.stores.place.CategoryPaletteStore
import app.parchment.stores.place.CategoryStore
import app.parchment.stores.place.PlaceStore
import app.parchment.stores.search.SearchStore
import app.parchment.services.search.SearchService
import app.parchment.services.directions.DirectionsService
import app.parchment.stores.directions.DirectionsStore
import app.parchment.services.system.lastKnownLocation
import app.parchment.components.map.layers.webString
import app.parchment.types.Coordinates
import app.parchment.stores.preferences.AppPreferences
import app.parchment.stores.preferences.DeviceOnlyStore
import app.parchment.services.preferences.PreferencesService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import java.io.File
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

private val Context.preferences by preferencesDataStore(name = "preferences")

class AppContainer(context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val storage = PreferenceStorage(context.preferences, scope)
    private val deviceStore = DeviceStore(
        SharedPreferencesStorage(context.getSharedPreferences("sessions", Context.MODE_PRIVATE)),
        KeystoreCipher(),
    )
    val api = ApiClient(AppInfo.defaultServer.url, AppInfo.userAgent, deviceStore::token)
    val healthService = HealthService(api)
    val authService = AuthService(api, PasskeyService())
    val userService = UserService(api)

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

    /** The map engine's client: web files the device has are answered locally. */
    val mapHttpClient: OkHttpClient = http.newBuilder()
        .addInterceptor(LocalWebFileInterceptor(ServerPreset.entries.map { it.webOrigin }.toSet(), basemapStyleService))
        .build()

    val themeStore = ThemeStore(storage)
    val mapStore = MapStore(storage)
    val appStore = AppStore(storage)
    val deviceIdStore = DeviceIdStore(storage)
    val serverStore = ServerStore(storage, api, healthService, AppInfo.defaultServer.url, AppInfo.presetServers.map { it.url })
    val authStore = AuthStore(storage, serverStore, deviceStore, authService, api)
    val layersStore = LayersStore(storage, LayersService(api), authStore, serverStore)
    val layerAppearanceStore = LayerAppearanceStore(storage, layersStore)
    val mapTimeStore = MapTimeStore(scope, layersStore, layerAppearanceStore)
    val placeService = PlaceService(api, scope)
    val placeStore = PlaceStore(scope, placeService, authStore, serverStore)
    val categoryPaletteStore = CategoryPaletteStore(storage, placeService)
    val searchService = SearchService(api)
    val categoryStore = CategoryStore(storage, searchService)
    val searchStore = SearchStore(
        scope,
        searchService,
        t = { key, args -> context.webString(key, args) },
        userLocation = { lastKnownLocation(context)?.let { Coordinates(it.latitude, it.longitude) } },
    ).also { search ->
        placeStore.seedLookup = { id -> search.state.value.results.firstOrNull { it.id == id } }
    }
    val directionsStore = DirectionsStore(
        scope,
        DirectionsService(api),
        placeService,
        storage,
        t = { key, args -> context.webString(key, args) },
        userLocation = { lastKnownLocation(context) },
    )
    val whatFreeWords = WhatFreeWordsService(context.assets)
    val appPreferences = AppPreferences(
        scope, PreferencesService(api), authStore, themeStore, mapStore, appStore, layerAppearanceStore,
        DeviceOnlyStore(storage), basemapStyleService.styleNames.keys,
    )
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> {
    error("AppContainer is provided by MainActivity")
}
