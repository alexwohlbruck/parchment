package app.parchment.components.car

import android.annotation.SuppressLint
import android.app.Presentation
import android.location.Location
import android.graphics.PointF
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.PowerManager
import android.view.Surface
import android.widget.FrameLayout
import app.parchment.components.map.readRoadGlyphs
import app.parchment.components.map.readRoads
import app.parchment.lib.car.RoamPose
import app.parchment.lib.car.RoamTracker
import app.parchment.lib.car.RoadRefresh
import app.parchment.services.car.CarMotion
import app.parchment.services.car.RoamLimitSource
import app.parchment.services.car.loadLimitWays
import app.parchment.lib.guidance.showsLimit
import app.parchment.lib.car.RoamRoads
import app.parchment.lib.car.RoamLaneCenter
import app.parchment.lib.location.RoadMatcher
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.FollowFrame
import app.parchment.lib.guidance.GuidanceFollowCamera
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.nextCameraMode
import app.parchment.lib.guidance.shownAt
import app.parchment.lib.guidance.onDivider
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import app.parchment.AppContainer
import app.parchment.components.map.engine.carRenderer
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.MapEngineId
import app.parchment.components.map.ALTERNATIVE_COLOR
import app.parchment.components.map.ALTERNATIVE_OPACITY
import app.parchment.components.map.AddedLayers
import app.parchment.components.map.GuidanceDeckRoute
import app.parchment.components.map.GuidanceDrawing
import app.parchment.components.map.LoadedStyle
import app.parchment.components.map.MarkerRenderer
import app.parchment.components.map.PlanViewProjection
import app.parchment.components.map.RuntimeLayers
import app.parchment.components.map.addGuidanceRoute
import app.parchment.components.map.addInSlot
import app.parchment.components.map.applyRenderQuality
import app.parchment.components.map.basemapLayerVisibility
import app.parchment.components.map.canvasStyle
import app.parchment.components.map.clearGuidanceRoute
import app.parchment.components.map.isLowEndDevice
import app.parchment.components.map.markers.GuidancePuck
import app.parchment.components.map.markers.NavigationMarker
import app.parchment.components.map.markers.addLocationDotImages
import app.parchment.components.map.markers.locationDotOptions
import app.parchment.components.map.paintDeckRoute
import app.parchment.components.map.paintGuidanceRoute
import app.parchment.components.map.poiAt
import app.parchment.components.map.savedPlaceAt
import app.parchment.components.map.quieted
import app.parchment.components.map.routeLine
import app.parchment.components.map.look.MapLook
import app.parchment.components.map.look.SUN_TICK_MS
import app.parchment.components.map.look.applyLayerVisibility
import app.parchment.components.ui.reduceMotion
import app.parchment.components.map.drawSavedPlaces
import app.parchment.components.map.savedPlaces
import app.parchment.components.map.savedPlacesVisibility
import app.parchment.lib.car.CLUSTER_FPS
import app.parchment.lib.car.CarFrameClock
import app.parchment.lib.car.CarArea
import app.parchment.lib.car.contains
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.carPlace
import app.parchment.lib.place.poiPartialPlace
import app.parchment.lib.car.carFollowPadding
import app.parchment.lib.car.carMapPadding
import app.parchment.lib.car.carHudArea
import app.parchment.lib.car.carSafeArea
import app.parchment.lib.car.clusterCameraMode
import app.parchment.lib.directions.segmentColors
import app.parchment.lib.guidance.CameraSprings
import app.parchment.lib.guidance.DeckProfile
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.RouteSpan
import app.parchment.lib.guidance.drawnVehicle
import app.parchment.lib.guidance.liftAt
import app.parchment.lib.guidance.navCameraMode
import app.parchment.lib.guidance.navPowerBudget
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.guidance.vehicleChoice
import app.parchment.lib.guidance.withGuidanceFixtures
import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.imagery.availableImagery
import app.parchment.lib.imagery.canPickPhotorealistic
import app.parchment.lib.imagery.drawnBasemap
import app.parchment.lib.imagery.imageryLayers
import app.parchment.lib.imagery.resolveImageryStack
import app.parchment.lib.map.Map3d
import app.parchment.lib.map.RenderQuality
import app.parchment.lib.map.antialiasingSamples
import app.parchment.lib.map.camera.LOCATE_ZOOM
import app.parchment.lib.map.carFrameCap
import app.parchment.lib.map.decksWanted
import app.parchment.lib.map.map3d
import app.parchment.lib.map.mapPlacementIntervalMs
import app.parchment.lib.map.mapRenderQuality
import app.parchment.lib.map.thermalTierOf
import app.parchment.lib.power.PowerSaver
import app.parchment.lib.mapstyle.Basemap
import app.parchment.lib.mapstyle.LayerGroups
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.styles.carPalette
import app.parchment.types.Coordinates
import java.time.Instant
import kotlin.math.floor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.modes.RenderMode
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * A map on the car (14h): a `MapView` in a `Presentation` on a `VirtualDisplay` over the host's surface. The map
 * outlives the host's surface: a new surface is attached to the same display, so guidance never loses its camera.
 * It draws the phone's map as the phone does: its look ([MapLook]) and basemap under the user's map settings, its
 * location dot, route lines, guidance vehicle and guidance camera, in the car's light or dark. Idle it sits north-up on
 * the car's location at the phone's pitch. The instrument cluster's ([cluster], 14h-c) is flat, at the battery tier.
 */
class CarMapSurface(
    private val carContext: CarContext,
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val cluster: Boolean = false,
) : SurfaceCallback {
    private var native: CarRenderer? = null
    private var hostSurface: Surface? = null
    private val frames = CarFrameClock()
    private var started = false
    private val power = carContext.getSystemService(PowerManager::class.java)
    private val heatListener = PowerManager.OnThermalStatusChangedListener { if (frames.visible) applyFrameCap() }

    fun setSessionVisible(value: Boolean) {
        started = value
        updateVisibility()
    }

    private fun updateVisibility() {
        val wasVisible = frames.visible
        frames.update(started, hostSurface != null)
        if (frames.visible == wasVisible) return
        native?.show(frames.visible)
        if (cluster) return
        if (frames.visible) {
            applyFrameCap()
            power.addThermalStatusListener(carContext.mainExecutor, heatListener)
            primeRoads()
        } else {
            clearRoads()
            power.removeThermalStatusListener(heatListener)
        }
    }
    private var nativeServer: String? = null
    private var nativeFailed = false
    private val wantsNative get() = !nativeFailed && container.mapEngineStore.engine.value == MapEngineId.Ressel

    private fun syncEngine() {
        val surface = hostSurface ?: return
        val size = displaySize ?: return
        if (wantsNative == (native != null) && (native == null || nativeServer == container.serverStore.selected.value)) return
        detachView()
        attachView(surface, size)
    }

    private var display: VirtualDisplay? = null
    private var displaySize: Triple<Int, Int, Int>? = null
    private var presentation: Presentation? = null
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var look: MapLook? = null
    private var planView: PlanViewProjection? = null
    private var loadedStyle: LoadedStyle? = null
    private var layerGroups: LayerGroups? = null
    private var styleInputs: StyleInputs? = null
    private var added: AddedLayers? = null
    private var shade: (() -> Unit)? = null
    private var dark = carContext.isDarkMode
    private var stable: CarArea? = null
    private var visible: CarArea? = null
    private var routes: List<List<Coordinates>> = emptyList()
    private var selected = 0
    private var guided: NavRoute? = null
    private var marker: NavigationMarker? = null
    private var puck: GuidancePuck? = null
    private var decks: GuidanceDeckRoute? = null
    private var deckProfile: DeckProfile? = null
    private var deckHidden: List<RouteSpan> = emptyList()
    private var painted: GuidanceDrawing? = null
    private var follow = GuidanceFollowCamera()
    private val roam = RoamTracker()
    private val roadMatcher = RoadMatcher()
    private var nearby = RoamRoads()
    private val laneCenter = RoamLaneCenter()
    private var roadRefresh = RoadRefresh()
    private var roadRead: Job? = null
    private val roamLimits = RoamLimitSource(scope, { loadLimitWays(container.mapHttpClient, it) }) {
        speedOverlay?.roamLimitKmh = it
    }
    private val roamSprings = CameraSprings()
    private var roamZoom: Double? = null
    private var roamLoop: Job? = null
    /** The camera eases to the car on Recenter; the roam loop leaves it alone until then. */
    private var easingUntil = 0L
    /** The last frame the roam loop placed; a standing car isn't placed again until something else moves the camera. */
    private var roamPlaced: List<Double>? = null
    private var speedOverlay: CarSpeedOverlay? = null
    private var following = true
    private var placed = false
    private var overview = false
    private var gesturing = false
    private var loop: Job? = null
    private var resume: Job? = null
    private var watchers: List<Job> = emptyList()
    private val lowEnd by lazy { carContext.isLowEndDevice() }

    /** Tells the screens to rebuild their map buttons when following stops or starts. */
    var onFollowingChange: (Boolean) -> Unit = {}

    /** A tap on the map; Android Auto shows the hidden map buttons again only for a fresh template. */
    var onTouch: () -> Unit = {}

    /** A saved place or POI tapped while browsing, as the phone's map opens it. */
    var onPlaceTap: (CarPlace) -> Unit = {}

    private var clickableLayers: List<String> = emptyList()

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        val surface = surfaceContainer.surface ?: return
        val size = Triple(surfaceContainer.width, surfaceContainer.height, surfaceContainer.dpi)
        hostSurface = surface
        updateVisibility()
        val current = display
        if (current != null && size == displaySize && wantsNative == (native != null) && (native == null || nativeServer == container.serverStore.selected.value)) {
            current.surface = surface
            return
        }
        if (displaySize != null && displaySize != size) {
            stable = null
            visible = null
        }
        detachView()
        attachView(surface, size)
        if (watchers.isEmpty()) watchers = listOfNotNull(watchLocation(), watchLook(), if (cluster) null else watchSavedPlaces())
    }

    /** Keeps the map; the next surface the host hands over is attached to it. */
    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        hostSurface = null
        updateVisibility()
        display?.surface = null
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        stable = stableArea.toArea()
        reframe()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = visibleArea.toArea()
        reframe()
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        leaveFollow()
        native?.pan(-distanceX.toDouble(), -distanceY.toDouble())
        map?.scrollBy(-distanceX, -distanceY, 0)
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        leaveFollow()
        native?.pan((velocityX / FLING_DAMPING).toDouble(), (velocityY / FLING_DAMPING).toDouble())
        map?.scrollBy(velocityX / FLING_DAMPING, velocityY / FLING_DAMPING, FLING_MS)
    }

    /** A pinch zooms like the buttons: the camera keeps following at the new zoom. */
    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        val by = kotlin.math.log2(scaleFactor.toDouble())
        if (following && zoomFollowing(by)) return
        native?.let { return it.zoomBy(by) }
        val current = map?.cameraPosition?.zoom ?: return
        map?.moveCamera(CameraUpdateFactory.zoomTo(current + by))
    }

    override fun onClick(x: Float, y: Float) {
        onTouch()
        // The host passes a tap on its faded controls through to the map; outside the stable area it only wakes them.
        if (guided == null && (stable ?: visible).contains(x, y)) placeAt(PointF(x, y))?.let(onPlaceTap)
    }

    /** The phone map's hit-test: a saved place's marker first, then the basemap's POIs. */
    private fun placeAt(tap: PointF): CarPlace? {
        native?.poi(tap.x, tap.y)?.let { (poi, at) -> return carPlace(poiPartialPlace(poi, at, Instant.now().toString())) }
        val map = map ?: return null
        map.savedPlaceAt(tap, density)?.let { id ->
            container.bookmarksStore.bookmarks.value.firstOrNull { it.id == id }?.let { return carPlace(it, container.strings) }
        }
        val (poi, point) = map.poiAt(tap, density, clickableLayers) ?: return null
        val at = point ?: map.projection.fromScreenLocation(tap).let { Coordinates(it.latitude, it.longitude) }
        return carPlace(poiPartialPlace(poi, at, Instant.now().toString()))
    }

    fun release() {
        hostSurface = null
        updateVisibility()
        loop?.cancel()
        roamLoop?.cancel()
        roamLoop = null
        resume?.cancel()
        watchers.forEach { it.cancel() }
        watchers = emptyList()
        loop = null
        detachView()
    }

    private fun attachView(surface: Surface, size: Triple<Int, Int, Int>) {
        val manager = carContext.getSystemService(DisplayManager::class.java)
        val virtual = manager.createVirtualDisplay("parchment-car", size.first, size.second, size.third, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY)
        display = virtual
        displaySize = size
        val shown = Presentation(carContext, virtual.display)
        val surface = container.themeStore.accent.value.carPalette(carContext).surface.at(dark)
        if (wantsNative) {
            nativeServer = container.serverStore.selected.value
            native = carRenderer(shown.context, container, cluster, ready = {
                if (presentation === shown) {
                    startCamera()
                    drawRoutes()
                    guided?.let(::startGuidance) ?: startRoam()
                    loadStyle()
                    applyFrameCap()
                    if (!cluster) drawSavedPlaces()
                    if (overview) showOverview()
                    native?.show(frames.visible)
                    primeRoads()
                }
            }, failed = {
                if (presentation === shown) {
                    nativeFailed = true
                    syncEngine()
                }
            })
        }
        val root = FrameLayout(shown.context)
        fun present(child: android.view.View) {
            root.addView(child, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            if (!cluster) speedOverlay = CarSpeedOverlay(shown.context, container).also {
                it.attach(root, dark)
                it.area = carHudArea(size.first, size.second, stable, visible)
            }
            shown.setContentView(root)
            presentation = shown
            shown.show()
        }
        native?.let { return present(it.view) }
        val options = MapLibreMapOptions.createFromAttributes(shown.context).textureMode(true).foregroundLoadColor(surface)
            .antialiasingSampleCount(currentQuality().antialiasingSamples)
        val view = MapView(shown.context, options)
        present(view)
        mapView = view
        view.onCreate(null)
        view.onStart()
        view.onResume()
        view.getMapAsync { loaded ->
            if (view !== mapView) return@getMapAsync
            map = loaded
            loaded.uiSettings.isLogoEnabled = false
            loaded.uiSettings.isAttributionEnabled = false
            loaded.uiSettings.isCompassEnabled = false
            look = MapLook(loaded, container.mapEngineAssets, container.shadeTuner)
            val plan = PlanViewProjection(loaded, view)
            planView = plan
            loaded.addOnCameraMoveListener { plan.update() }
            loaded.addOnCameraIdleListener { shade?.invoke() }
            startCamera()
            loadStyle()
            applyFrameCap()
            guided?.let(::startGuidance) ?: startRoam()
        }
    }

    private fun detachView() {
        clearRoads()
        stopGuidance()
        native?.close()
        native = null
        nativeServer = null
        roamPlaced = null
        roamLoop?.cancel()
        roamLoop = null
        speedOverlay?.detach()
        speedOverlay = null
        mapView?.run { onPause(); onStop(); onDestroy() }
        presentation?.dismiss()
        display?.release()
        mapView = null
        map = null
        style = null
        look = null
        planView = null
        loadedStyle = null
        styleInputs = null
        added = null
        shade = null
        presentation = null
        display = null
        displaySize = null
        placed = false
    }

    private fun startCamera() {
        if (guided != null) return
        if (routes.isNotEmpty()) fitPreview() else recenter()
    }

    private fun reframe() {
        roamPlaced = null
        speedOverlay?.area = displaySize?.let { (width, height) -> carHudArea(width, height, stable, visible) }
        when {
            guided != null -> if (overview) showOverview()
            routes.isNotEmpty() -> fitPreview()
            following && !roaming -> recenter()
        }
    }

    // Style

    /** Repaints the accents after the phone's colours change, such as a new wallpaper. */
    fun recolor() {
        scope.launch { applyLook() }
    }

    fun setDark(dark: Boolean) {
        if (dark == this.dark) return
        this.dark = dark
        speedOverlay?.dark = dark
        loadStyle()
    }

    private data class StyleInputs(val variant: MapStyleVariant, val server: String, val decks: Boolean, val imagery: List<ImagerySource>)

    /** The phone's basemap: its imagery stack under the satellite and hybrid basemaps, else the standard one. */
    private fun currentStyleInputs(): StyleInputs {
        val settings = container.mapStore.settings.value
        val available = availableImagery(container.layersStore.library.value.layers, canPickPhotorealistic(container.authStore.permissions.value))
        val imagery = resolveImageryStack(settings.satelliteImagery, available)
        val basemap = drawnBasemap(settings.storedBasemap, imagery)
        val shown = map3d()
        return StyleInputs(
            settings.variant(dark, basemap), container.serverStore.selected.value,
            decksWanted(shown.terrain, shown.objects, basemap == Basemap.Standard),
            if (basemap == Basemap.Standard) emptyList() else imagery,
        )
    }

    /** Only the MapLibre cluster needs the flat style. */
    private fun map3d(): Map3d {
        if (cluster && native == null) return Map3d.Flat
        val settings = container.mapStore.settings.value
        return map3d(settings.terrain3d, settings.objects3d, settings.buildings3d, settings.shadowMode, (container.powerStore.saver.value != PowerSaver.Off))
    }

    private fun loadStyle() {
        val inputs = currentStyleInputs()
        styleInputs = inputs
        native?.let {
            it.style(inputs.variant, inputs.imagery, map3d(), container.mapStore.settings.value.labels)
            applyFrameCap()
            if (!cluster) drawSavedPlaces()
            return
        }
        scope.launch {
            val basemap = container.basemapStyleService.load(inputs.variant, inputs.server, MapProjection.Mercator, inputs.decks)
            val canvas = canvasStyle(basemap, inputs.variant)
            val map = map ?: return@launch
            val look = look ?: return@launch
            look.prepare(canvas)
            clickableLayers = canvas.clickableLayers
            map.setStyle(Style.Builder().fromJson(canvas.json)) { loaded ->
                style = loaded
                primeRoads()
                loadedStyle = LoadedStyle(loaded, canvas)
                layerGroups = basemap.layerGroups
                look.styleLoaded(loaded, canvas, layerVisibility(basemap.layerGroups), map3d().buildings)
                planView?.styleLoaded(globe = false)
                added = AddedLayers(loaded).also { it.sync(RuntimeLayers(imageryLayers(inputs.imagery))) { false } }
                if (!cluster) drawSavedPlaces()
                addLayers(loaded)
                drawRoutes()
                drawGuidanceRoute()
                drawDot()
                scope.launch { applyLook() }
            }
        }
    }

    /** Restyles when the settings change the basemap, else redraws the look; moves the sun every minute. */
    private fun watchLook() = scope.launch {
        launch {
            while (true) {
                delay(SUN_TICK_MS)
                shade?.invoke()
            }
        }
        merge(
            container.mapStore.settings, container.powerStore.saver, container.layersStore.library, container.serverStore.selected,
            container.authStore.permissions, container.themeStore.accent, container.mapEngineStore.engine,
        ).collect {
            syncEngine()
            if (native != null) return@collect loadStyle()
            if (map == null) return@collect
            if (currentStyleInputs() != styleInputs) loadStyle() else applyLook()
        }
    }

    private suspend fun applyLook() {
        val loaded = loadedStyle ?: return
        val look = look ?: return
        val groups = layerGroups ?: return
        val settings = container.mapStore.settings.value
        val shown = map3d()
        loaded.style.applyLayerVisibility(layerVisibility(groups))
        dressDot(loaded.style)
        paintPreviewLines(loaded.style)
        painted = null
        look.setBuildings3d(loaded.style, loaded.source.controls.buildings3d, shown.buildings)
        look.setTerrain(loaded, shown.terrain, shown.objects)
        look.setObjects(loaded, shown.objects, settings.seasons, reduceMotion(carContext.contentResolver, container.powerStore.saver.value))
        if (loadedStyle !== loaded) return
        shade = look.shade(loaded, shown.buildings, shown.shadows, density.toDouble(), container.shadeTuner.overrides.value, System::currentTimeMillis)
        applyFrameCap()
        shadeWhenIdle()
    }

    /** Shading needs the style's tiles, so the first sun waits for the map to settle. */
    private fun shadeWhenIdle() {
        val view = mapView ?: return
        if (shade == null) return
        view.addOnDidBecomeIdleListener(object : MapView.OnDidBecomeIdleListener {
            override fun onDidBecomeIdle() {
                view.removeOnDidBecomeIdleListener(this)
                shade?.invoke()
            }
        })
    }

    /** The user's layers, quieted while guiding as the phone's guidance quiets them. */
    private fun layerVisibility(groups: LayerGroups): Map<String, Boolean> {
        val guiding = guided != null
        val settings = container.mapStore.settings.value.quieted(guiding)
        val stationStep = container.guidanceStore.transit.state.value.stationGuide != null
        return withGuidanceFixtures(basemapLayerVisibility(groups, settings, container.layersStore.library.value), guiding, stationStep)
    }

    private val density get() = presentation?.context?.resources?.displayMetrics?.density ?: 1f

    private fun primary() = container.themeStore.accent.value.carPalette(carContext).primary.at(dark)

    /** The phone's Material You primary, which the car's driving lines take in place of the driving colour. */
    private fun accent() = "#%06x".format(primary() and 0xFFFFFF)

    private fun paintPreviewLines(style: Style) {
        val colors = segmentColors(DRIVING, null, accent())
        style.getLayer(CASE_LAYER)?.setProperties(PropertyFactory.lineColor(colors.case))
        style.getLayer(LINE_LAYER)?.setProperties(PropertyFactory.lineColor(colors.main))
    }

    /** The phone's trip line in the route slot, alternatives faded under it as guidance offers them, and its location dot. */
    private fun addLayers(style: Style) {
        style.addSource(GeoJsonSource(ROUTE_SOURCE))
        val chosen = Expression.eq(Expression.get("selected"), true)
        style.addInSlot(routeLine(ALT_LAYER, ROUTE_SOURCE, ALTERNATIVE_COLOR, ALT_WIDTH)
            .withProperties(PropertyFactory.lineOpacity(ALTERNATIVE_OPACITY)).withFilter(Expression.not(chosen)), "route")
        val colors = segmentColors(DRIVING, null, accent())
        style.addInSlot(routeLine(CASE_LAYER, ROUTE_SOURCE, colors.case, CASE_WIDTH).withFilter(chosen), "route")
        style.addInSlot(routeLine(LINE_LAYER, ROUTE_SOURCE, colors.main, LINE_WIDTH).withFilter(chosen), "route")
        dressDot(style)
    }

    // Saved places

    /** Redraws the saved places the layers sheet has switched on whenever the library or the switches change. */
    private fun watchSavedPlaces() = scope.launch {
        merge(
            container.collectionsStore.collections, container.bookmarksStore.bookmarks, container.privatePointsStore.points,
            container.layersStore.layerVisibility, container.layersStore.groupVisibility, container.authStore.signedIn,
        ).collect { drawSavedPlaces() }
    }

    private fun drawSavedPlaces() {
        val context = presentation?.context ?: return
        val collections = container.collectionsStore.collections.value
        val bookmarks = container.bookmarksStore.bookmarks.value
        val visibility = savedPlacesVisibility(container.strings, collections, bookmarks, container.layersStore.layerVisibility.value,
            container.layersStore.groupVisibility.value, container.authStore.signedIn.value && guided == null)
        val places = savedPlaces(collections, bookmarks, container.privatePointsStore.points.value, visibility)
        native?.let { return it.saved(places, dark) }
        style?.drawSavedPlaces(places, MarkerRenderer(context), if (dark) "dark" else "light")
    }

    // Location

    /**
     * Free roam: each gated fix, snapped to the street it's on, feeds the roam loop, which glides the car's arrow and a
     * heading-up camera between them; fixes lost in a tunnel are dead-reckoned. The cluster's map moves its dot with
     * each fix, north-up.
     */
    private fun watchLocation() = scope.launch {
        if (!cluster) {
            val location = container.carPlanner.location
            launch {
                while (isActive) {
                    delay(COAST_TICK_MS)
                    location.coast()
                }
            }
            location.motion.filterNotNull().collect { motion ->
                trackMotion(motion)
                if (guided == null && frames.visible) refreshRoads(motion.position)
            }
            return@launch
        }
        container.carPlanner.location.position.filterNotNull().collect { here ->
            if (guided != null) return@collect
            drawDot()
            if (following && routes.isEmpty()) moveTo(here, animate = true)
        }
    }

    private fun trackMotion(motion: CarMotion) {
        val snap = if (guided == null) roadMatcher.match(motion.track, nearby.roads) else null
        if (guided == null && frames.visible && speedOverlay != null && container.navigationPreferencesStore.guidance.value.speedDisplay.showsLimit) {
            roamLimits.update(container.serverStore.selected.value, motion.track, snap, motion.atMs)
        } else roamLimits.clear()
        snap?.let { container.carPlanner.location.follow(motion.track, it.position, it.bearing) }
        val shown = laneCenter.position(motion.track, snap, nearby.lanes)
        roam.push(shown, motion.speed, snap?.bearing ?: motion.heading, motion.atMs / 1000.0)
    }

    /** The first fix can arrive before the renderer opens or while the host hides its surface. */
    private fun primeRoads() {
        if (cluster || !frames.visible || guided != null) return
        clearRoads()
        container.carPlanner.location.motion.value?.let { refreshRoads(it.position) }
    }

    private fun refreshRoads(at: Coordinates) {
        val renderer = native
        if ((renderer == null && style == null) || roadRead?.isActive == true) return
        val window = roadRefresh
        if (!window.due(at, android.os.SystemClock.elapsedRealtime(), nearby.roads.isEmpty())) return
        if (renderer != null) {
            roadRead = scope.launch { acceptRoads(renderer.roads(at)) }
        } else {
            val current = style
            val revision = window.revision
            current.readRoads(at) { if (style === current && roadRefresh === window && revision == window.revision) acceptRoads(RoamRoads(it)) }
        }
    }

    private fun acceptRoads(lines: RoamRoads) {
        val first = nearby.roads.isEmpty() && lines.roads.isNotEmpty()
        nearby = lines
        // Match the latest fresh fix immediately. Never advance dead reckoning twice for the same sample.
        if (!first) return
        val motion = container.carPlanner.location.motion.value ?: return
        if (!motion.track.estimated && System.currentTimeMillis() - motion.atMs in 0L..1_000L) trackMotion(motion)
    }

    private fun clearRoads() {
        roamLimits.clear()
        roadRead?.cancel()
        roadRead = null
        roadRefresh = RoadRefresh()
        nearby = RoamRoads()
        laneCenter.reset()
        roadMatcher.reset()
    }

    private val roaming get() = !cluster && guided == null && roam.sample(nowSec()) != null

    private fun nowSec() = System.currentTimeMillis() / 1000.0

    private fun startRoam() {
        if (cluster || roamLoop?.isActive == true) return
        roamSprings.reset()
        roamLoop = scope.launch { roamFrames() }
    }

    /** The idle map's loop: the car's arrow where the fixes put it and, while following, the camera on it. */
    private suspend fun roamFrames() {
        var last = 0L
        var dotOff = false
        while (scope.isActive && guided == null) {
            if (frames.awaitFrame()) last = 0L
            val now = System.nanoTime()
            val dt = if (last == 0L) 0.0 else (now - last) / 1e9
            last = now
            val pose = roam.sample(nowSec()) ?: continue
            if (!dotOff) {
                dotOff = true
                drawDot()
            }
            drawRoamPuck(pose)
            if (!following || routes.isNotEmpty() || System.currentTimeMillis() < easingUntil) continue
            val frame = roamFrame(pose, dt) ?: continue
            val key = frame.round()
            if (key == roamPlaced) continue
            roamPlaced = key
            place(frame.at, frame.zoom, frame.pitch, frame.bearing, if (cluster) frame.focal else 0.5)
        }
    }

    private fun FollowFrame.round() = listOf(at.lat * 1e6, at.lng * 1e6, zoom * 100, pitch * 10, bearing * 10).map { kotlin.math.round(it) }

    /** Heading-up on the car, as Google Maps idles; north-up and the tilt follow the phone's camera setting. */
    private fun roamFrame(pose: RoamPose, dt: Double): FollowFrame? {
        viewportHeightDp() ?: return null
        val mode = roamCameraMode()
        val heading = pose.heading ?: roamSprings.bearing?.value ?: 0.0
        val bearing = if (mode == CameraMode.NorthUp) 0.0 else heading
        val pitch = if (mode == CameraMode.Follow3d) ROAM_PITCH else 0.0
        val zoom = roamZoom ?: LOCATE_ZOOM
        return FollowFrame(pose.position, roamSprings.zoom(zoom, dt), roamSprings.pitch(pitch, dt), roamSprings.bearing(bearing, dt), 0.5)
    }

    private fun roamCameraMode() = navCameraMode(container.navigationPreferencesStore.guidance.value.cameraMode, navPowerBudget(container.powerStore.saver.value))

    /** The car's arrow while no guidance runs: the guidance vehicle, turned to the car's course, a dot until it has one. */
    private fun drawRoamPuck(pose: RoamPose) {
        val prefs = container.navigationPreferencesStore.guidance.value
        val estimated = container.carPlanner.location.motion.value?.track?.estimated == true
        val state = PuckState(pose.position, pose.heading ?: 0.0, 0.0, pose.speed, snapped = false, stepIndex = 0, estimated = estimated)
        val choice = drawnVehicle(vehicleChoice(prefs.vehicle, DRIVING), navPowerBudget(container.powerStore.saver.value).allow3d, estimated)
        native?.let { return it.draw(choice, state, pose.position, pose.heading) }
        ensurePuck()?.draw(choice, state, pose.position, pose.heading, 0.0)
    }

    private fun ensurePuck(): GuidancePuck? {
        puck?.let { return it }
        val map = map ?: return null
        val view = mapView ?: return null
        val disc = NavigationMarker(map, view)
        marker = disc
        return GuidancePuck(map, disc::draw).also { puck = it }
    }

    /** The camera mode the car's idle map shows, as the phone's camera button steps through them. */
    val cameraMode get() = roamCameraMode()

    fun cycleCameraMode() {
        val budget = navPowerBudget(container.powerStore.saver.value)
        container.navigationPreferencesStore.updateGuidance { it.copy(cameraMode = nextCameraMode(it.cameraMode, budget)) }
        onFollowingChange(following)
    }

    /** The phone's location dot through the location component, which a symbol layer can't match on 3D terrain. */
    @SuppressLint("MissingPermission")
    private fun dressDot(style: Style) {
        val map = map ?: return
        val context = presentation?.context ?: return
        style.addLocationDotImages(primary(), density)
        val options = locationDotOptions(context, primary(), pulse = false)
        map.locationComponent.run {
            if (isLocationComponentActivated) return applyStyle(options)
            activateLocationComponent(LocationComponentActivationOptions.builder(context, style)
                .useDefaultLocationEngine(false).locationComponentOptions(options).build())
            renderMode = RenderMode.NORMAL
        }
    }

    /** The dot outside guidance; guidance draws its vehicle instead. */
    @SuppressLint("MissingPermission")
    private fun drawDot() {
        if (guided == null && (cluster || !roaming)) native?.locate(container.carPlanner.here)
        val component = map?.locationComponent?.takeIf { it.isLocationComponentActivated } ?: return
        val at = if (guided == null && (cluster || !roaming)) container.carPlanner.here else null
        component.isLocationComponentEnabled = at != null
        at?.let { component.forceLocationUpdate(Location(DOT_PROVIDER).apply { latitude = it.lat; longitude = it.lng }) }
    }

    // Frame rate

    /** The phone's render quality, which steps down with battery saver and heat; frames are capped for the head unit. */
    private fun applyFrameCap() {
        if (cluster) {
            native?.let { return it.pace(CLUSTER_FPS) }
            val map = map ?: return
            mapView?.setMaximumFps(CLUSTER_FPS)
            map.applyRenderQuality(RenderQuality.Battery)
            return
        }
        val thermal = thermalTierOf(power.currentThermalStatus)
        val saving = container.powerStore.saver.value != PowerSaver.Off
        val fps = carFrameCap(gesturing, guided != null, saving, thermal, heavy3d = map3d().terrain)
        frames.fps = fps
        native?.let { return it.pace(fps) }
        val map = map ?: return
        mapView?.setMaximumFps(fps)
        val quality = currentQuality()
        map.applyRenderQuality(quality)
        map.setPlacementInterval(mapPlacementIntervalMs(quality, thermal))
    }

    /** The cluster's map is always at the battery tier; the main screen's steps down with battery saver and heat. */
    private fun currentQuality(): RenderQuality {
        if (cluster) return RenderQuality.Battery
        val thermal = thermalTierOf(carContext.getSystemService(PowerManager::class.java).currentThermalStatus)
        return mapRenderQuality((container.powerStore.saver.value != PowerSaver.Off), lowEnd, thermal)
    }

    // Preview

    fun showPreview(lines: List<List<Coordinates>>, selected: Int) {
        routes = lines
        this.selected = selected
        following = false
        drawRoutes()
        fitPreview()
    }

    fun clearPreview() {
        routes = emptyList()
        drawRoutes()
        recenter()
    }

    private fun drawRoutes() {
        native?.let { return it.preview(routes, selected) }
        val style = style ?: return
        val features = routes.indices.sortedBy { it == selected }.map { i -> line(routes[i]).apply { addBooleanProperty("selected", i == selected) } }
        style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    private fun line(points: List<Coordinates>) = Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lng, it.lat) }))

    private fun fitPreview() = fit(routes.flatten())

    /** Flat and north-up first, so the fit is measured in the plan view's projection rather than the pitched one. */
    private fun fit(points: List<Coordinates>) {
        native?.let {
            val pad = carMapPadding(it.view.width, it.view.height, followArea())
            roamPlaced = null
            return it.fit(points, IntArray(4) { i -> pad[i] + PADDING })
        }
        val view = mapView ?: return
        val map = map ?: return
        if (points.size < 2) return
        val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lng) }).build()
        val (left, top, right, bottom) = carMapPadding(view.width, view.height, followArea())
        roamPlaced = null
        map.setPadding(0, 0, 0, 0)
        map.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(map.cameraPosition).tilt(0.0).bearing(0.0).build()))
        planView?.update()
        map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, left + PADDING, top + PADDING, right + PADDING, bottom + PADDING))
    }

    // Guidance

    /** Draws the guided route and follows the vehicle while a session runs; back to the idle map when it ends. */
    fun setGuiding(route: NavRoute?) {
        if (route == guided) return
        clearRoads()
        val started = guided == null && route != null
        stopGuidance()
        guided = route
        routes = emptyList()
        overview = false
        drawRoutes()
        drawDot()
        if (!cluster) drawSavedPlaces()
        layerGroups?.let { groups -> style?.applyLayerVisibility(layerVisibility(groups)) }
        applyFrameCap()
        if (route == null) {
            if (native != null) loadStyle()
            loop?.cancel()
            loop = null
            recenter()
            startRoam()
            primeRoads()
            return
        }
        roamLoop?.cancel()
        roamLoop = null
        startGuidance(route)
        if (started) {
            following = true
            follow = GuidanceFollowCamera()
            loop?.cancel()
            loop = scope.launch { drawFrames() }
        }
    }

    private fun startGuidance(route: NavRoute) {
        native?.let { it.guide(route); loadStyle(); return }
        val map = map ?: return
        val view = mapView ?: return
        val disc = NavigationMarker(map, view)
        marker = disc
        puck = GuidancePuck(map, disc::draw)
        if (!cluster) decks = GuidanceDeckRoute(map, view, route, onProfile = { deckProfile = it }, onHidden = {
            deckHidden = it
            painted = null
        })
        drawGuidanceRoute()
    }

    private fun stopGuidance() {
        native?.guide(null)
        decks?.remove()
        decks = null
        puck?.clearVehicle()
        puck = null
        marker?.remove()
        marker = null
        painted = null
        style?.clearGuidanceRoute()
    }

    private fun drawGuidanceRoute() {
        val style = style ?: return
        val route = guided ?: return style.clearGuidanceRoute()
        style.addGuidanceRoute(route, ROUTE_WIDTH_SCALE)
        painted = null
    }

    /** Greys the route behind the traveller to the metre, as the phone does. */
    private fun paintTravelled(route: NavRoute, s: Double) {
        val drawing = GuidanceDrawing(route, floor(s))
        if (drawing == painted) return
        painted = drawing
        native?.progress(drawing.travelled)
        style?.paintGuidanceRoute(drawing, deckHidden, accent())
        if (decks != null) map?.paintDeckRoute(drawing, accent())
    }

    /**
     * The phone's guidance loop ([GuidanceFollowCamera]): each frame places the vehicle and, while following, springs the
     * camera to the framing, closer in at each turn. It reads the painted lane arrows ahead from this map, as the phone
     * reads them from its own, so lanes show while the phone is locked.
     */
    private suspend fun drawFrames() {
        val store = container.guidanceStore
        var last = 0L
        var lookedAt = 0L
        while (scope.isActive) {
            if (frames.awaitFrame()) last = 0L
            val now = System.nanoTime()
            val dt = if (last == 0L) 0.0 else (now - last) / 1e9
            last = now
            val base = guided ?: continue
            val route = if (native != null) base.dividerRoute else base
            val sample = store.samplePuck() ?: continue
            val puck = if (route === base) sample else sample.onDivider(base)
            val shown = if (route === base) puck.shownAt(route) else puck.position
            val facing = container.facingService.sample()
            val prefs = container.navigationPreferencesStore.guidance.value
            val budget = navPowerBudget(container.powerStore.saver.value)
            val vehicle = drawnVehicle(vehicleChoice(prefs.vehicle, travelModeAt(route, puck.s)), budget.allow3d && (native != null || !cluster), puck.estimated)
            native?.draw(vehicle, puck, shown, facing?.bearing)
            this.puck?.draw(vehicle, puck, shown, facing?.bearing, liftAt(deckProfile, puck.s))
            paintTravelled(route, puck.s)
            if (native == null && !cluster && now - lookedAt > LANE_LOOK_NS) {
                lookedAt = now
                store.lookForLanes { at, onRead -> style.readRoadGlyphs(at, onRead) }
            }
            val pull = follow.hold(facing)
            if (!following) continue
            val mode = if (cluster && native == null) clusterCameraMode(prefs.cameraMode) else navCameraMode(prefs.cameraMode, budget)
            val frame = follow.frame(route, puck, shown, mode, prefs.bearingMode, viewportHeightDp() ?: continue, pull, System.currentTimeMillis(), dt)
            place(frame.at, frame.zoom, frame.pitch, frame.bearing, if (cluster) frame.focal else 0.5)
        }
    }

    private fun followArea(): CarArea? {
        val view = native?.view ?: mapView ?: return null
        return carSafeArea(view.width, view.height, stable, visible)
    }

    /** The framing works in dp, as on the phone, so a dense head unit frames the same road as a sparse one. */
    private fun viewportHeightDp(): Double? {
        val area = followArea() ?: return null
        return ((area.bottom - area.top) / density).toDouble().takeIf { it > 0 }
    }

    private fun place(at: Coordinates, zoom: Double, pitch: Double, bearing: Double, focal: Double) {
        if (guided != null) roamPlaced = null
        val view = native?.view ?: mapView ?: return
        val area = followArea() ?: return
        val (left, top, right, bottom) = if (focal == 0.5) carMapPadding(view.width, view.height, area) else carFollowPadding(view.width, view.height, area, focal)
        native?.let { return it.camera(MapCamera(at.lat, at.lng, zoom, bearing, pitch), intArrayOf(left, top, right, bottom)) }
        map?.setPadding(left, top, right, bottom)
        map?.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(LatLng(at.lat, at.lng)).zoom(zoom).tilt(pitch).bearing(bearing).build()))
    }

    // Moving the map

    val isFollowing get() = following

    val isGuiding get() = guided != null

    /** The zoom buttons: following carries on at the new zoom; a panned map zooms where it is. */
    fun zoom(by: Double) {
        if (following && zoomFollowing(by)) return
        native?.zoomBy(by)
        map?.animateCamera(CameraUpdateFactory.zoomBy(by))
    }

    /** Shifts the follow camera's zoom; false when nothing is following yet, so the map zooms directly. */
    private fun zoomFollowing(by: Double): Boolean {
        if (guided != null) {
            follow.nudgeZoom(by)
            return true
        }
        if (!roaming) {
            roamZoom = ((roamZoom ?: native?.zoom ?: map?.cameraPosition?.zoom ?: LOCATE_ZOOM) + by).coerceIn(MIN_ROAM_ZOOM, MAX_ROAM_ZOOM)
            return false
        }
        roamZoom = ((roamZoom ?: LOCATE_ZOOM) + by).coerceIn(MIN_ROAM_ZOOM, MAX_ROAM_ZOOM)
        return true
    }

    /** The rest of the trip at a glance, flat and north-up, until Recenter. */
    fun showOverview() {
        val route = guided ?: return
        overview = true
        setFollowing(false)
        resume?.cancel()
        val s = container.guidanceStore.samplePuck()?.s ?: 0.0
        val ahead = route.points.filterIndexed { i, _ -> route.cumulative[i] >= s }
        fit(listOfNotNull(container.guidanceStore.samplePuck()?.position) + ahead)
    }

    private fun leaveFollow() {
        setFollowing(false)
        resume?.cancel()
        resume = scope.launch {
            delay(RESUME_AFTER_MS)
            if (routes.isEmpty()) recenter()
        }
    }

    private fun setFollowing(on: Boolean) {
        if (following == on) return
        following = on
        if (on) follow.reset()
        onFollowingChange(on)
    }

    fun recenter() {
        resume?.cancel()
        roamPlaced = null
        overview = false
        setFollowing(true)
        if (guided != null) return
        roam.sample(nowSec())?.let { pose ->
            if (routes.isNotEmpty()) return
            roamSprings.reset()
            val frame = roamFrame(pose, 0.0) ?: return
            if (native != null) return place(frame.at, frame.zoom, frame.pitch, frame.bearing, if (cluster) frame.focal else 0.5)
            val view = mapView ?: return
            val area = followArea() ?: return
            val (left, top, right, bottom) = carMapPadding(view.width, view.height, area)
            map?.setPadding(left, top, right, bottom)
            map?.easeCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(frame.at.lat, frame.at.lng))
                .zoom(frame.zoom).tilt(frame.pitch).bearing(frame.bearing).build()), MOVE_MS)
            easingUntil = System.currentTimeMillis() + MOVE_MS
            return
        }
        // Without a fix, the last known place, so the map never opens on the open ocean.
        val here = container.carPlanner.here ?: container.carPlanner.lastPlace ?: return
        moveTo(here, animate = false)
        drawDot()
    }

    /**
     * Centres [here] in the visible area, north-up at the pitch the phone's map was left at; the first move jumps to
     * the phone's Locate zoom, later ones keep the user's zoom.
     */
    private fun moveTo(here: Coordinates, animate: Boolean) {
        // The display's size, not the view's: the view isn't laid out yet when the map first loads.
        val (width, height) = displaySize ?: return
        val (left, top, right, bottom) = carMapPadding(width, height, carSafeArea(width, height, stable, visible))
        val ease = animate && placed
        val pitch = if (cluster && native == null) 0.0 else container.mapStore.persistedCamera?.pitch ?: 0.0
        native?.let {
            placed = true
            return it.camera(MapCamera(here.lat, here.lng, if (ease) it.zoom ?: LOCATE_ZOOM else LOCATE_ZOOM, pitch = pitch), intArrayOf(left, top, right, bottom))
        }
        val map = map ?: return
        map.setPadding(left, top, right, bottom)
        val update = CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(LatLng(here.lat, here.lng)).zoom(if (ease) map.cameraPosition.zoom else LOCATE_ZOOM).bearing(0.0).tilt(pitch).build())
        if (ease) map.easeCamera(update, MOVE_MS) else map.moveCamera(update)
        placed = true
    }

    private fun Rect.toArea() = CarArea(left, top, right, bottom)

    private companion object {
        const val ROUTE_SOURCE = "car-route"
        const val DOT_PROVIDER = "car"
        const val ALT_LAYER = "car-route-alt"
        const val CASE_LAYER = "car-route-case"
        const val LINE_LAYER = "car-route-line"
        const val DRIVING = "driving"
        const val LINE_WIDTH = 8f
        const val CASE_WIDTH = 12f
        /** The guided route at the width Google Maps draws it on a head unit, seen from further than a phone. */
        const val ROUTE_WIDTH_SCALE = 1.6
        const val ALT_WIDTH = 6f
        const val PADDING = 48
        const val RESUME_AFTER_MS = 8_000L
        const val MOVE_MS = 800
        const val FLING_DAMPING = 8f
        const val COAST_TICK_MS = 1_000L
        const val FLING_MS = 300L
        const val LANE_LOOK_NS = 500_000_000L
        /** Google Maps' idle tilt in 3D, gentler than guidance's. */
        const val ROAM_PITCH = 45.0
        const val MIN_ROAM_ZOOM = 3.0
        const val MAX_ROAM_ZOOM = 20.0
    }
}
