package app.parchment.components.car

import android.app.Presentation
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.PowerManager
import android.view.Surface
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import app.parchment.AppContainer
import app.parchment.components.map.LoadedStyle
import app.parchment.components.map.MarkerRenderer
import app.parchment.components.map.PlanViewProjection
import app.parchment.components.map.basemapLayerVisibility
import app.parchment.components.map.canvasStyle
import app.parchment.components.map.look.MapLook
import app.parchment.components.map.look.SUN_TICK_MS
import app.parchment.components.map.look.applyLayerVisibility
import app.parchment.components.ui.reduceMotion
import app.parchment.components.map.drawSavedPlaces
import app.parchment.components.map.savedPlaces
import app.parchment.components.map.savedPlacesVisibility
import app.parchment.lib.car.CLUSTER_FPS
import app.parchment.lib.car.CarArea
import app.parchment.lib.car.carMapPadding
import app.parchment.lib.car.carMapPalette
import app.parchment.lib.car.carRouteProgress
import app.parchment.lib.car.carTrimStep
import app.parchment.lib.car.clusterCameraMode
import app.parchment.lib.guidance.BearingMode
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.FramingInput
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.frameCamera
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.map.Map3d
import app.parchment.lib.map.RenderQuality
import app.parchment.lib.map.carFrameCap
import app.parchment.lib.map.carRenderQuality
import app.parchment.lib.map.map3d
import app.parchment.lib.map.thermalTierOf
import app.parchment.lib.mapstyle.LayerGroups
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.types.Coordinates
import kotlin.math.abs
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
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.maps.TerrainLoadMode
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonOptions
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * A map on the car (14h): a `MapView` in a `Presentation` on a `VirtualDisplay` over the host's surface. The map
 * outlives the host's surface: a new surface is attached to the same display, so guidance never loses its camera.
 * It draws the phone's map look ([MapLook]) under the user's map settings, in the car's light or dark. Idle it sits
 * north-up on the car's location; while guiding it follows as the phone does, framed in the stable area. The instrument
 * cluster's ([cluster], 14h-c) shows only the route and the puck, flat, at the battery tier.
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
    private var shade: (() -> Unit)? = null
    private var dark = carContext.isDarkMode
    private var stable: CarArea? = null
    private var visible: CarArea? = null
    private var routes: List<List<Coordinates>> = emptyList()
    private var selected = 0
    private var guided: NavRoute? = null
    private var shownProgress = -1.0
    private var following = true
    private var placed = false
    private var overview = false
    private var gesturing = false
    private var loop: Job? = null
    private var resume: Job? = null
    private var watchers: List<Job> = emptyList()

    /** Tells the screens to rebuild their map buttons when following stops or starts. */
    var onFollowingChange: (Boolean) -> Unit = {}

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

    override fun onClick(x: Float, y: Float) = recenter()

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
        val view = MapView(shown.context, MapLibreMapOptions.createFromAttributes(shown.context).textureMode(true))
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
        }
    }

    private fun detachView() {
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

    fun setDark(dark: Boolean) {
        if (dark == this.dark) return
        this.dark = dark
        loadStyle()
    }

    private data class StyleInputs(val variant: MapStyleVariant, val server: String, val decks: Boolean)

    private fun currentStyleInputs() =
        StyleInputs(container.mapStore.settings.value.variant(dark), container.serverStore.selected.value, map3d().decks)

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
            map.setStyle(Style.Builder().fromJson(canvas.json)) { loaded ->
                style = loaded
                loadedStyle = LoadedStyle(loaded, canvas)
                layerGroups = basemap.layerGroups
                look.styleLoaded(loaded, canvas, layerVisibility(basemap.layerGroups), map3d().buildings)
                planView?.styleLoaded(globe = false)
                if (!cluster) drawSavedPlaces()
                addLayers(loaded)
                drawRoutes()
                drawPuck()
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
        merge(container.mapStore.settings, container.powerStore.saver, container.layersStore.library, container.serverStore.selected).collect {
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

    private fun layerVisibility(groups: LayerGroups) =
        basemapLayerVisibility(groups, container.mapStore.settings.value, container.layersStore.library.value)

    private val density get() = presentation?.context?.resources?.displayMetrics?.density ?: 1f

    private fun addLayers(style: Style) {
        val palette = carMapPalette(dark)
        style.addImage(CarPuck.DOT, CarPuck.dot(palette, density))
        style.addImage(CarPuck.ARROW, CarPuck.arrow(palette, density))
        style.addSource(GeoJsonSource(ROUTE_SOURCE))
        style.addSource(GeoJsonSource(GUIDE_SOURCE, GeoJsonOptions().withLineMetrics(true)))
        style.addSource(GeoJsonSource(PUCK_SOURCE))
        val chosen = Expression.eq(Expression.get("selected"), true)
        style.addLayer(routeLayer(ALT_CASE_LAYER, ROUTE_SOURCE, palette.alternateCasing, CASING_WIDTHS).withFilter(Expression.not(chosen)))
        style.addLayer(routeLayer(ALT_LAYER, ROUTE_SOURCE, palette.alternate, LINE_WIDTHS).withFilter(Expression.not(chosen)))
        style.addLayer(routeLayer(CASE_LAYER, ROUTE_SOURCE, palette.routeCasing, CASING_WIDTHS).withFilter(chosen))
        style.addLayer(routeLayer(LINE_LAYER, ROUTE_SOURCE, palette.route, LINE_WIDTHS).withFilter(chosen))
        style.addLayer(routeLayer(GUIDE_CASE_LAYER, GUIDE_SOURCE, palette.routeCasing, CASING_WIDTHS))
        style.addLayer(routeLayer(GUIDE_LAYER, GUIDE_SOURCE, palette.route, LINE_WIDTHS))
        style.addLayer(SymbolLayer(PUCK_LAYER, PUCK_SOURCE).withProperties(
            PropertyFactory.iconImage(Expression.get("icon")),
            PropertyFactory.iconRotate(Expression.get("bearing")),
            PropertyFactory.iconRotationAlignment(Property.ICON_ROTATION_ALIGNMENT_MAP),
            PropertyFactory.iconPitchAlignment(Property.ICON_PITCH_ALIGNMENT_MAP),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
        ))
        shownProgress = -1.0
    }

    private fun routeLayer(id: String, source: String, color: Int, widths: List<Pair<Float, Float>>) = LineLayer(id, source).withProperties(
        PropertyFactory.lineColor(color),
        PropertyFactory.lineWidth(Expression.interpolate(Expression.exponential(1.5f), Expression.zoom(),
            *widths.map { (zoom, width) -> Expression.stop(zoom, width) }.toTypedArray())),
        PropertyFactory.lineCap(Property.LINE_CAP_ROUND),
        PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
    )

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
            container.layersStore.groupVisibility.value, container.authStore.signedIn.value)
        val places = savedPlaces(collections, bookmarks, container.privatePointsStore.points.value, visibility)
        style.drawSavedPlaces(places, MarkerRenderer(context), if (dark) "dark" else "light")
    }

    // Location

    /** Moves the dot with each fix while not guiding, and keeps the map on it while following. */
    private fun watchLocation() = scope.launch {
        container.carPlanner.location.position.filterNotNull().collect { here ->
            if (guided != null) return@collect
            drawPuck()
            if (following && routes.isEmpty()) moveTo(here, animate = true)
        }
    }

    private fun drawPuck(puck: PuckState? = null) {
        val source = style?.getSourceAs<GeoJsonSource>(PUCK_SOURCE) ?: return
        val at = puck?.position ?: if (guided == null) container.carPlanner.here else null
        if (at == null) return source.setGeoJson(FeatureCollection.fromFeatures(emptyList()))
        source.setGeoJson(Feature.fromGeometry(Point.fromLngLat(at.lng, at.lat)).apply {
            addStringProperty("icon", if (puck != null) CarPuck.ARROW else CarPuck.DOT)
            addNumberProperty("bearing", puck?.bearing ?: 0.0)
        })
    }

    // Frame rate

    private fun applyFrameCap() {
        if (cluster) {
            mapView?.setMaximumFps(CLUSTER_FPS)
            map?.setRenderQuality(MapLibreMap.RENDER_QUALITY_BATTERY)
            return
        }
        val power = carContext.getSystemService(PowerManager::class.java)
        val thermal = thermalTierOf(power.currentThermalStatus)
        val saving = container.powerStore.saving.value
        mapView?.setMaximumFps(carFrameCap(gesturing, guided != null, saving, thermal, heavy3d = map3d().terrain))
        val battery = carRenderQuality(saving, thermal) == RenderQuality.Battery
        map?.setRenderQuality(if (battery) MapLibreMap.RENDER_QUALITY_BATTERY else MapLibreMap.RENDER_QUALITY_BALANCED)
        map?.setTerrainLoadMode(if (battery) TerrainLoadMode.PERFORMANCE else TerrainLoadMode.BALANCED)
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
        style.getSourceAs<GeoJsonSource>(GUIDE_SOURCE)?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(guided?.let { line(it.points) })))
        shownProgress = -1.0
    }

    private fun line(points: List<Coordinates>) = Feature.fromGeometry(LineString.fromLngLats(points.map { Point.fromLngLat(it.lng, it.lat) }))

    /** Hides the part of the route already driven, as Google Maps does. */
    private fun trimTravelled(route: NavRoute, puck: PuckState) {
        val progress = carRouteProgress(puck.s, route.length)
        val step = carTrimStep(route.length)
        if (abs(progress - shownProgress) < step) return
        val style = style ?: return
        shownProgress = progress
        val palette = carMapPalette(dark)
        listOf(GUIDE_CASE_LAYER to palette.routeCasing, GUIDE_LAYER to palette.route).forEach { (id, color) ->
            style.getLayerAs<LineLayer>(id)?.setProperties(PropertyFactory.lineGradient(Expression.interpolate(Expression.linear(), Expression.lineProgress(),
                Expression.stop(progress, Expression.color(color and 0x00FFFFFF)),
                Expression.stop((progress + step / 2).coerceAtMost(1.0), Expression.color(color)))))
        }
    }

    private fun fitPreview() = fit(routes.flatten())

    private fun fit(points: List<Coordinates>) {
        val view = mapView ?: return
        if (points.size < 2) return
        val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lng) }).build()
        val (left, top, right, bottom) = carMapPadding(view.width, view.height, visible ?: stable)
        map?.setPadding(0, 0, 0, 0)
        map?.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, left + PADDING, top + PADDING, right + PADDING, bottom + PADDING))
    }

    // Guidance

    /** Draws the guided route and follows the puck while a session runs; back to the idle map when it ends. */
    fun setGuiding(route: NavRoute?) {
        if (route == guided) return
        val started = guided == null && route != null
        guided = route
        routes = emptyList()
        overview = false
        drawRoutes()
        applyFrameCap()
        if (route == null) {
            loop?.cancel()
            loop = null
            drawPuck()
            recenter()
        } else if (started) {
            following = true
            loop?.cancel()
            loop = scope.launch { drawFrames() }
        }
    }

    private suspend fun drawFrames() {
        val store = container.guidanceStore
        while (scope.isActive) {
            val route = guided
            val puck = store.samplePuck()
            if (route != null && puck != null) {
                drawPuck(puck)
                trimTravelled(route, puck)
                if (following) follow(route, puck)
            }
            delay(1000L / if (cluster) CLUSTER_FPS else carFrameCap(gesturing, true, false))
        }
    }

    private fun follow(route: NavRoute, puck: PuckState) {
        val view = mapView ?: return
        val area = stable ?: CarArea(0, 0, view.width, view.height)
        val height = (area.bottom - area.top).toDouble()
        if (height <= 0) return
        val mode = if (cluster) clusterCameraMode(container.navigationPreferencesStore.guidance.value.cameraMode) else CameraMode.Follow3d
        val target = frameCamera(FramingInput(route, puck, mode, BearingMode.LookAhead, travelModeAt(route, puck.s), height))
        val desired = area.top + target.focal * height
        val bottom = (view.height - area.top - 2 * (desired - area.top)).toInt().coerceAtLeast(0)
        map?.setPadding(area.left, area.top, view.width - area.right, bottom)
        map?.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(LatLng(puck.position.lat, puck.position.lng)).zoom(target.zoom).tilt(target.pitch).bearing(target.bearing).build()))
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
        map?.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().tilt(0.0).bearing(0.0).build()))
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
        drawPuck()
    }

    /** Centres [here] in the visible area; the first move jumps to [IDLE_ZOOM], later ones keep the user's zoom. */
    private fun moveTo(here: Coordinates, animate: Boolean) {
        val map = map ?: return
        // The display's size, not the view's: the view isn't laid out yet when the map first loads.
        val (width, height) = displaySize ?: return
        val (left, top, right, bottom) = carMapPadding(width, height, visible)
        map.setPadding(left, top, right, bottom)
        val ease = animate && placed
        val update = CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(LatLng(here.lat, here.lng)).zoom(if (ease) map.cameraPosition.zoom else IDLE_ZOOM).bearing(0.0).tilt(0.0).build())
        if (ease) map.easeCamera(update, MOVE_MS) else map.moveCamera(update)
        placed = true
    }

    private fun Rect.toArea() = CarArea(left, top, right, bottom)

    private companion object {
        const val ROUTE_SOURCE = "car-route"
        const val GUIDE_SOURCE = "car-guide"
        const val PUCK_SOURCE = "car-puck"
        const val ALT_CASE_LAYER = "car-route-alt-case"
        const val ALT_LAYER = "car-route-alt"
        const val CASE_LAYER = "car-route-case"
        const val LINE_LAYER = "car-route-line"
        const val GUIDE_CASE_LAYER = "car-guide-case"
        const val GUIDE_LAYER = "car-guide-line"
        const val PUCK_LAYER = "car-puck"
        val LINE_WIDTHS = listOf(10f to 4f, 14f to 7f, 17f to 14f, 20f to 36f)
        val CASING_WIDTHS = listOf(10f to 6f, 14f to 10f, 17f to 19f, 20f to 46f)
        const val IDLE_ZOOM = 15.0
        const val PADDING = 48
        const val RESUME_AFTER_MS = 8_000L
        const val MOVE_MS = 800
        const val FLING_DAMPING = 8f
        const val FLING_MS = 300L
    }
}
