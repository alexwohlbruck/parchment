package app.parchment.components.car

import android.Manifest
import android.content.ComponentCallbacks
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.car.app.AppManager
import androidx.car.app.CarContext
import androidx.car.app.Screen
import androidx.car.app.ScreenManager
import androidx.car.app.Session
import androidx.car.app.navigation.NavigationManager
import androidx.car.app.navigation.NavigationManagerCallback
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.parchment.AppContainer
import app.parchment.ParchmentApp
import app.parchment.lib.car.CarNavigateRequest
import app.parchment.lib.car.carNavigateRequest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The car app on the head unit (14h): the map surface, the screens, and Android Auto's navigation state, all reading
 * the phone's one [app.parchment.stores.guidance.GuidanceStore]. The car never owns guidance.
 */
class CarMainSession : Session() {
    lateinit var container: AppContainer
        private set
    lateinit var map: CarMapSurface
        private set
    lateinit var placeIcons: CarPlaceIcons
        private set
    private lateinit var navigation: NavigationManager

    /** Android Auto's test drive: the next guidance in this session drives its route (`NF-7`). */
    private var autoDrive = false
    private var watching: AutoCloseable? = null

    override fun onCreateScreen(intent: Intent): Screen {
        container = (carContext.applicationContext as ParchmentApp).container
        placeIcons = CarPlaceIcons(carContext, lifecycleScope, container.basemapStyleService, container.categoryPaletteStore)
        map = CarMapSurface(carContext, container, lifecycleScope)
        map.onFollowingChange = { refreshTop() }
        map.onTouch = ::refreshTop
        map.onPlaceTap = { place -> carContext.getCarService(ScreenManager::class.java).push(CarPreviewScreen(carContext, this, place)) }
        carContext.getCarService(AppManager::class.java).setSurfaceCallback(map)
        navigation = carContext.getCarService(NavigationManager::class.java)
        navigation.setNavigationManagerCallback(object : NavigationManagerCallback {
            override fun onStopNavigation() {
                if (container.guidanceStore.state.value.isActive) container.carStoppedForOther.value = true
                container.guidanceStore.end()
            }

            override fun onAutoDriveEnabled() {
                autoDrive = true
            }
        })
        val colors = object : ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: Configuration) {
                map.recolor()
                refreshTop()
            }

            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = Unit
        }
        carContext.applicationContext.registerComponentCallbacks(colors)
        lifecycleScope.launch { container.themeStore.accent.drop(1).collect { refreshTop() } }
        lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                container.carConnected.value = true
                watching = container.carPlanner.location.watch()
            }

            override fun onStop(owner: LifecycleOwner) {
                container.carConnected.value = false
                watching?.close()
                watching = null
            }

            override fun onDestroy(owner: LifecycleOwner) {
                carContext.applicationContext.unregisterComponentCallbacks(colors)
                map.release()
                if (autoDrive) container.stopSimulatingGuidance()
                if (container.guidanceStore.state.value.isActive) navigation.navigationEnded()
            }
        })
        followGuidance()
        val home = CarHomeScreen(carContext, this)
        handle(intent, home)?.let { next ->
            carContext.getCarService(ScreenManager::class.java).push(home)
            return next
        }
        return home
    }

    override fun onNewIntent(intent: Intent) {
        val screens = carContext.getCarService(ScreenManager::class.java)
        handle(intent, screens.top)?.let(screens::push)
    }

    override fun onCarConfigurationChanged(newConfiguration: Configuration) {
        map.setDark(carContext.isDarkMode)
        refreshTop()
    }

    /** "Navigate to" from the Assistant or another app: a point goes to the preview, text to Search. */
    private fun handle(intent: Intent, from: Screen): Screen? {
        if (intent.action != CarContext.ACTION_NAVIGATE) return null
        val uri = intent.dataString ?: return null
        return when (val request = carNavigateRequest(uri, container.strings.t("guidance.arrival.destination"))) {
            is CarNavigateRequest.To -> CarPreviewScreen(carContext, this, request.place)
            is CarNavigateRequest.Search -> CarSearchScreen(carContext, this, request.query)
            null -> null
        }
    }

    /** Opens guidance on the car whenever a session runs, wherever it was started; back to the map when it ends. */
    private fun followGuidance() {
        lifecycleScope.launch {
            container.guidanceStore.state.map { it.route }.distinctUntilChanged().collect { route ->
                map.setGuiding(route)
                refreshTop()
            }
        }
        lifecycleScope.launch {
            container.guidanceStore.state.map { it.isActive }.distinctUntilChanged().collect { active ->
                val screens = carContext.getCarService(ScreenManager::class.java)
                if (active) {
                    navigation.navigationStarted()
                    if (screens.top !is CarNavigationScreen) screens.push(CarNavigationScreen(carContext, this@CarMainSession))
                } else {
                    navigation.navigationEnded()
                    screens.popToRoot()
                }
            }
        }
    }

    /** Rebuilds the showing screen, whose map buttons follow the map's mode. */
    private fun refreshTop() {
        val screens = carContext.getCarService(ScreenManager::class.java)
        if (screens.stackSize > 0) screens.top.invalidate()
    }

    fun updateTrip(trip: androidx.car.app.navigation.model.Trip) = navigation.updateTrip(trip)

    /** Start runs the phone's path: location first, then guidance, with the test drive when Android Auto asked for one. */
    fun start(trip: app.parchment.types.TripOption, onBlocked: (String) -> Unit) {
        val granted = ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            val coarse = ContextCompat.checkSelfPermission(carContext, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
            onBlocked(container.strings.t(if (coarse) "guidance.car.permission.precise" else "guidance.car.permission.location"))
            requestLocation()
            return
        }
        if (autoDrive) container.simulateGuidance(TEST_DRIVE_MPS)
        container.discardResumableGuidance()
        container.guidanceStore.start(trip, 0)
        container.guidanceOpenRequests.update { it + 1 }
        if (container.guidanceStore.state.value.backgroundUnavailable) onBlocked(container.strings.t("guidance.background.unavailable"))
    }

    /** Asks on the phone; once granted, the car's location starts at once. */
    fun requestLocation(onGranted: () -> Unit = {}) {
        carContext.requestPermissions(listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) { granted, _ ->
            if (granted.isEmpty()) return@requestPermissions
            container.carPlanner.location.retry()
            onGranted()
        }
    }

    private companion object {
        const val TEST_DRIVE_MPS = 15.0
    }
}
