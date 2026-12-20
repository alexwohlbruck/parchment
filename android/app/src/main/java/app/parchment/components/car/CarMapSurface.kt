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
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import app.parchment.AppContainer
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
import app.parchment.lib.car.CarArea
import app.parchment.lib.car.contains
import app.parchment.lib.car.CarPlace
import app.parchment.lib.car.carPlace
import app.parchment.lib.place.poiPartialPlace
import app.parchment.lib.car.carFollowPadding
import app.parchment.lib.car.carMapPadding
import app.parchment.lib.car.clusterCameraMode
import app.parchment.lib.directions.segmentColors
import app.parchment.lib.guidance.CameraSprings
import app.parchment.lib.guidance.DeckProfile
import app.parchment.lib.guidance.FacingPull
import app.parchment.lib.guidance.FramingInput
import app.parchment.lib.guidance.FramingSpeed
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.RouteSpan
import app.parchment.lib.guidance.drawnPoint
import app.parchment.lib.guidance.drawnVehicle
import app.parchment.lib.guidance.frameCamera
import app.parchment.lib.guidance.framingSpeed
import app.parchment.lib.guidance.holdBearing
import app.parchment.lib.guidance.holdZoom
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
    private val springs = CameraSprings()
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
        val current = display
        if (current != null && size == displaySize) {
            current.surface = surface
            return
        }
        detachView()
        attachView(surface, size)
        if (watchers.isEmpty()) watchers = listOfNotNull(watchLocation(), watchLook(), if (cluster) null else watchSavedPlaces())
    }

    /** Keeps the map; the next surface the host hands over is attached to it. */
    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) {
        display?.surface = null
    }

    override fun onStableAreaChanged(stableArea: Rect) {
        stable = stableArea.toArea()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) {
        visible = visibleArea.toArea()
        reframe()
    }

    override fun onScroll(distanceX: Float, distanceY: Float) {
        leaveFollow()
        map?.scrollBy(-distanceX, -distanceY, 0)
    }

    override fun onFling(velocityX: Float, velocityY: Float) {
        leaveFollow()
        map?.scrollBy(velocityX / FLING_DAMPING, velocityY / FLING_DAMPING, FLING_MS)
    }

    override fun onScale(focusX: Float, focusY: Float, scaleFactor: Float) {
        leaveFollow()
        val current = map?.cameraPosition?.zoom ?: return
        map?.moveCamera(CameraUpdateFactory.zoomTo(current + kotlin.math.log2(scaleFactor.toDouble())))
    }

    override fun onClick(x: Float, y: Float) {
        onTouch()
        // The host passes a tap on its faded controls through to the map; outside the stable area it only wakes them.
        if (guided == null && (stable ?: visible).contains(x, y)) placeAt(PointF(x, y))?.let(onPlaceTap)
    }

    /** The phone map's hit-test: a saved place's marker first, then the basemap's POIs. */
    private fun placeAt(tap: PointF): CarPlace? {
        val map = map ?: return null
        map.savedPlaceAt(tap, density)?.let { id ->
            container.bookmarksStore.bookmarks.value.firstOrNull { it.id == id }?.let { return carPlace(it, container.strings) }
        }
        val (poi, point) = map.poiAt(tap, density, clickableLayers) ?: return null
        val at = point ?: map.projection.fromScreenLocation(tap).let { Coordinates(it.latitude, it.longitude) }
        return carPlace(poiPartialPlace(poi, at, Instant.now().toString()))
    }

    fun release() {
        loop?.cancel()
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
        val options = MapLibreMapOptions.createFromAttributes(shown.context).textureMode(true).foregroundLoadColor(surface)
            .antialiasingSampleCount(currentQuality().antialiasingSamples)
        val view = MapView(shown.context, options)
        shown.setContentView(view)
        shown.show()
        presentation = shown
        mapView = view
        view.onCreate(null)
        view.onStart()
        view.onResume()
        view.getMapAsync { loaded ->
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
            guided?.let(::startGuidance)
        }
    }

    private fun detachView() {
        stopGuidance()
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
        when {
            guided != null -> if (overview) showOverview()
            routes.isNotEmpty() -> fitPreview()
            following -> recenter()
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

    /** The cluster stays flat; the main screen draws the user's 3D. */
    private fun map3d(): Map3d {
        if (cluster) return Map3d.Flat
        val settings = container.mapStore.settings.value
        return map3d(settings.terrain3d, settings.objects3d, settings.buildings3d, settings.shadowMode, container.powerStore.saving.value)
    }

    private fun loadStyle() {
        val inputs = currentStyleInputs()
        styleInputs = inputs
        scope.launch {
            val basemap = container.basemapStyleService.load(inputs.variant, inputs.server, MapProjection.Mercator, inputs.decks)
            val canvas = canvasStyle(basemap, inputs.variant)
            val map = map ?: return@launch
            val look = look ?: return@launch
            look.prepare(canvas)
            clickableLayers = canvas.clickableLayers
            map.setStyle(Style.Builder().fromJson(canvas.json)) { loaded ->
                style = loaded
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
            container.authStore.permissions, container.themeStore.accent,
        ).collect {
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
        val style = style ?: return
        val context = presentation?.context ?: return
        val collections = container.collectionsStore.collections.value
        val bookmarks = container.bookmarksStore.bookmarks.value
        val visibility = savedPlacesVisibility(container.strings, collections, bookmarks, container.layersStore.layerVisibility.value,
            container.layersStore.groupVisibility.value, container.authStore.signedIn.value && guided == null)
        val places = savedPlaces(collections, bookmarks, container.privatePointsStore.points.value, visibility)
        style.drawSavedPlaces(places, MarkerRenderer(context), if (dark) "dark" else "light")
    }

    // Location

    /** Moves the dot with each fix while not guiding, and keeps the map on it while following. */
    private fun watchLocation() = scope.launch {
        container.carPlanner.location.position.filterNotNull().collect { here ->
            if (guided != null) return@collect
            drawDot()
            if (following && routes.isEmpty()) moveTo(here, animate = true)
        }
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
        val component = map?.locationComponent?.takeIf { it.isLocationComponentActivated } ?: return
        val at = if (guided == null) container.carPlanner.here else null
        component.isLocationComponentEnabled = at != null
        at?.let { component.forceLocationUpdate(Location(DOT_PROVIDER).apply { latitude = it.lat; longitude = it.lng }) }
    }

    // Frame rate

    /** The phone's render quality, which steps down with battery saver and heat; frames are capped for the head unit. */
    private fun applyFrameCap() {
        val map = map ?: return
        if (cluster) {
            mapView?.setMaximumFps(CLUSTER_FPS)
            map.applyRenderQuality(RenderQuality.Battery)
            return
        }
        val power = carContext.getSystemService(PowerManager::class.java)
        val thermal = thermalTierOf(power.currentThermalStatus)
        val saving = container.powerStore.saving.value
        mapView?.setMaximumFps(carFrameCap(gesturing, guided != null, saving, thermal, heavy3d = map3d().terrain))
        val quality = currentQuality()
        map.applyRenderQuality(quality)
        map.setPlacementInterval(mapPlacementIntervalMs(quality, thermal))
    }

    /** The cluster's map is always at the battery tier; the main screen's steps down with battery saver and heat. */
    private fun currentQuality(): RenderQuality {
        if (cluster) return RenderQuality.Battery
        val thermal = thermalTierOf(carContext.getSystemService(PowerManager::class.java).currentThermalStatus)
        return mapRenderQuality(container.powerStore.saving.value, lowEnd, thermal)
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
        val style = style ?: return
        val features = routes.indices.sortedBy { it == selected }.map { i -> line(routes[i]).apply { addBooleanProperty("selected", i == selected) } }
        style.getSourceAs<GeoJsonSource>(ROUTE_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    private fun line(points: List<Coordinates>) = Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lng, it.lat) }))

    private fun fitPreview() = fit(routes.flatten())

    /** Flat and north-up first, so the fit is measured in the plan view's projection rather than the pitched one. */
    private fun fit(points: List<Coordinates>) {
        val view = mapView ?: return
        val map = map ?: return
        if (points.size < 2) return
        val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lng) }).build()
        val (left, top, right, bottom) = carMapPadding(view.width, view.height, visible ?: stable)
        map.setPadding(0, 0, 0, 0)
        map.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(map.cameraPosition).tilt(0.0).bearing(0.0).build()))
        planView?.update()
        map.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, left + PADDING, top + PADDING, right + PADDING, bottom + PADDING))
    }

    // Guidance

    /** Draws the guided route and follows the vehicle while a session runs; back to the idle map when it ends. */
    fun setGuiding(route: NavRoute?) {
        if (route == guided) return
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
            loop?.cancel()
            loop = null
            recenter()
            return
        }
        startGuidance(route)
        if (started) {
            following = true
            springs.reset()
            loop?.cancel()
            loop = scope.launch { drawFrames() }
        }
    }

    private fun startGuidance(route: NavRoute) {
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
        style?.paintGuidanceRoute(drawing, deckHidden, accent())
        if (decks != null) map?.paintDeckRoute(drawing, accent())
    }

    /** The phone's guidance loop: each frame places the vehicle and, while following, springs the camera to the framing. */
    private suspend fun drawFrames() {
        val store = container.guidanceStore
        val speed = FramingSpeed()
        var heldZoom: Double? = null
        var heldFacing: Double? = null
        var last = 0L
        while (scope.isActive) {
            delay(1000L / if (cluster) CLUSTER_FPS else carFrameCap(gesturing, true, false))
            val now = System.nanoTime()
            val dt = if (last == 0L) 0.0 else (now - last) / 1e9
            last = now
            val route = guided ?: continue
            val puck = store.samplePuck() ?: continue
            val shown = if (puck.snapped) drawnPoint(route, puck.s) else puck.position
            val travelMode = travelModeAt(route, puck.s)
            val facing = container.facingService.sample()
            val prefs = container.navigationPreferencesStore.guidance.value
            val budget = navPowerBudget(container.powerStore.saver.value)
            val vehicle = drawnVehicle(vehicleChoice(prefs.vehicle, travelMode), budget.allow3d && !cluster)
            this.puck?.draw(vehicle, puck, shown, facing?.bearing, liftAt(deckProfile, puck.s))
            paintTravelled(route, puck.s)
            heldFacing = facing?.compass?.let { holdBearing(heldFacing, it) }
            if (!following) continue
            val mode = if (cluster) clusterCameraMode(prefs.cameraMode) else navCameraMode(prefs.cameraMode, budget)
            val pull = heldFacing?.takeIf { facing != null && facing.weight > 0 }?.let { FacingPull(it, facing!!.weight) }
            val input = FramingInput(route, puck, mode, prefs.bearingMode, travelMode, viewportHeightDp() ?: continue,
                speed = speed.step(framingSpeed(route, puck, travelMode), System.currentTimeMillis() / 1000.0), facing = pull)
            val target = frameCamera(input)
            heldZoom = holdZoom(heldZoom, target.zoom, target.framingManeuver)
            place(shown, springs.zoom(heldZoom, dt), springs.pitch(target.pitch, dt), springs.bearing(target.bearing, dt), target.focal)
        }
    }

    private fun followArea(): CarArea? {
        val view = mapView ?: return null
        return stable ?: CarArea(0, 0, view.width, view.height)
    }

    /** The framing works in dp, as on the phone, so a dense head unit frames the same road as a sparse one. */
    private fun viewportHeightDp(): Double? {
        val area = followArea() ?: return null
        return ((area.bottom - area.top) / density).toDouble().takeIf { it > 0 }
    }

    private fun place(at: Coordinates, zoom: Double, pitch: Double, bearing: Double, focal: Double) {
        val view = mapView ?: return
        val area = followArea() ?: return
        val (left, top, right, bottom) = carFollowPadding(view.width, view.height, area, focal)
        map?.setPadding(left, top, right, bottom)
        map?.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(LatLng(at.lat, at.lng)).zoom(zoom).tilt(pitch).bearing(bearing).build()))
    }

    // Moving the map

    val isFollowing get() = following

    val isGuiding get() = guided != null

    fun zoom(by: Double) {
        leaveFollow()
        map?.animateCamera(CameraUpdateFactory.zoomBy(by))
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
        if (on) springs.reset()
        onFollowingChange(on)
    }

    fun recenter() {
        resume?.cancel()
        overview = false
        setFollowing(true)
        if (guided != null) return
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
        val map = map ?: return
        // The display's size, not the view's: the view isn't laid out yet when the map first loads.
        val (width, height) = displaySize ?: return
        val (left, top, right, bottom) = carMapPadding(width, height, visible)
        map.setPadding(left, top, right, bottom)
        val ease = animate && placed
        val pitch = if (cluster) 0.0 else container.mapStore.persistedCamera?.pitch ?: 0.0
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
        const val FLING_MS = 300L
    }
}
