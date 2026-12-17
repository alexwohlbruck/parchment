package app.parchment.components.car

import android.app.Presentation
import android.graphics.Color
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.PowerManager
import androidx.car.app.CarContext
import androidx.car.app.SurfaceCallback
import androidx.car.app.SurfaceContainer
import app.parchment.AppContainer
import app.parchment.components.map.MarkerRenderer
import app.parchment.components.map.drawSavedPlaces
import app.parchment.components.map.savedPlaces
import app.parchment.components.map.savedPlacesVisibility
import app.parchment.lib.car.CLUSTER_FPS
import app.parchment.lib.car.clusterCameraMode
import app.parchment.lib.directions.modeColor
import app.parchment.lib.guidance.BearingMode
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.FramingInput
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.frameCamera
import app.parchment.lib.guidance.travelModeAt
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.map.RenderQuality
import app.parchment.lib.map.carFrameCap
import app.parchment.lib.map.carRenderQuality
import app.parchment.lib.map.thermalTierOf
import app.parchment.types.Coordinates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * A map on the car (14h): a `MapView` in a `Presentation` on a `VirtualDisplay` over the host's surface, map only. Idle
 * it sits north-up on the puck; while guiding it follows as the phone does, framed in the host's stable area. The main
 * screen's also shows the saved places; the instrument cluster's ([cluster], 14h-c) shows only the route and the puck,
 * flat, at the battery tier.
 */
class CarMapSurface(
    private val carContext: CarContext,
    private val container: AppContainer,
    private val scope: CoroutineScope,
    private val cluster: Boolean = false,
) : SurfaceCallback {
    private var display: VirtualDisplay? = null
    private var presentation: Presentation? = null
    private var mapView: MapView? = null
    private var map: MapLibreMap? = null
    private var style: Style? = null
    private var dark = carContext.isDarkMode
    private var stable = Rect()
    private var routes: List<List<Coordinates>> = emptyList()
    private var selected = 0
    private var guided: NavRoute? = null
    private var following = true
    private var gesturing = false
    private var loop: Job? = null
    private var resume: Job? = null
    private var saved: Job? = null

    /** Tells the screens to rebuild their map buttons when following stops or starts. */
    var onFollowingChange: (Boolean) -> Unit = {}

    override fun onSurfaceAvailable(surfaceContainer: SurfaceContainer) {
        val surface = surfaceContainer.surface ?: return
        val manager = carContext.getSystemService(DisplayManager::class.java)
        val virtual = manager.createVirtualDisplay(
            "parchment-car", surfaceContainer.width, surfaceContainer.height, surfaceContainer.dpi, surface,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY,
        )
        display = virtual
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
            loadStyle()
            applyFrameCap()
            recenter()
        }
        if (!cluster) watchSavedPlaces()
    }

    override fun onSurfaceDestroyed(surfaceContainer: SurfaceContainer) = release()

    override fun onStableAreaChanged(stableArea: Rect) {
        stable = Rect(stableArea)
        if (routes.isNotEmpty()) fitPreview()
    }

    override fun onVisibleAreaChanged(visibleArea: Rect) = Unit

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
        saved?.cancel()
        mapView?.run { onPause(); onStop(); onDestroy() }
        presentation?.dismiss()
        display?.release()
        mapView = null
        map = null
        style = null
        presentation = null
        display = null
    }

    // Style

    fun setDark(dark: Boolean) {
        if (dark == this.dark) return
        this.dark = dark
        loadStyle()
    }

    /** The user's basemap in the car's light or dark, with none of the phone's overlays. */
    private fun loadStyle() {
        scope.launch {
            val variant = container.mapStore.settings.value.variant(dark)
            val built = container.basemapStyleService.load(variant, container.serverStore.selected.value, MapProjection.Mercator)
            map?.setStyle(Style.Builder().fromJson(built.json)) { loaded ->
                style = loaded
                if (!cluster) drawSavedPlaces()
                addLayers(loaded)
                drawRoutes()
            }
        }
    }

    private fun addLayers(style: Style) {
        style.addSource(GeoJsonSource(ROUTE_SOURCE))
        style.addSource(GeoJsonSource(PUCK_SOURCE))
        val driving = Color.parseColor(modeColor("driving"))
        style.addLayer(LineLayer(OTHER_LAYER, ROUTE_SOURCE).withFilter(Expression.eq(Expression.get("selected"), false)).withProperties(
            PropertyFactory.lineColor(Color.parseColor("#6b7280")), PropertyFactory.lineOpacity(0.55f), PropertyFactory.lineWidth(7f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ))
        style.addLayer(LineLayer(CASE_LAYER, ROUTE_SOURCE).withFilter(Expression.eq(Expression.get("selected"), true)).withProperties(
            PropertyFactory.lineColor(Color.BLACK), PropertyFactory.lineOpacity(0.35f), PropertyFactory.lineWidth(11f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ))
        style.addLayer(LineLayer(LINE_LAYER, ROUTE_SOURCE).withFilter(Expression.eq(Expression.get("selected"), true)).withProperties(
            PropertyFactory.lineColor(driving), PropertyFactory.lineWidth(7f),
            PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND),
        ))
        style.addLayer(CircleLayer(PUCK_LAYER, PUCK_SOURCE).withProperties(
            PropertyFactory.circleRadius(9f), PropertyFactory.circleColor(driving),
            PropertyFactory.circleStrokeColor(Color.WHITE), PropertyFactory.circleStrokeWidth(3f),
        ))
    }

    // Saved places

    /** Redraws the saved places the layers sheet has switched on whenever the library or the switches change. */
    private fun watchSavedPlaces() {
        saved?.cancel()
        saved = scope.launch {
            merge(
                container.collectionsStore.collections, container.bookmarksStore.bookmarks, container.privatePointsStore.points,
                container.layersStore.layerVisibility, container.layersStore.groupVisibility, container.authStore.signedIn,
            ).collect { drawSavedPlaces() }
        }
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

    // Frame rate

    private fun applyFrameCap() {
        if (cluster) {
            mapView?.setMaximumFps(CLUSTER_FPS)
            map?.setRenderQuality(MapLibreMap.RENDER_QUALITY_BATTERY)
            return
        }
        val power = carContext.getSystemService(PowerManager::class.java)
        val thermal = thermalTierOf(power.currentThermalStatus)
        val terrain = container.mapStore.settings.value.terrain3d
        val saving = container.powerStore.saving.value
        mapView?.setMaximumFps(carFrameCap(gesturing, guided != null, saving, thermal, heavy3d = terrain))
        map?.setRenderQuality(
            when (carRenderQuality(saving, thermal)) {
                RenderQuality.Battery -> MapLibreMap.RENDER_QUALITY_BATTERY
                else -> MapLibreMap.RENDER_QUALITY_BALANCED
            },
        )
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
        val source = style?.getSourceAs<GeoJsonSource>(ROUTE_SOURCE) ?: return
        val lines = guided?.let { listOf(it.points) } ?: routes
        val chosen = if (guided != null) 0 else selected
        val features = lines.indices.sortedBy { it == chosen }.map { i ->
            Feature.fromGeometry(LineString.fromLngLats(lines[i].map { Point.fromLngLat(it.lng, it.lat) })).apply {
                addBooleanProperty("selected", i == chosen)
            }
        }
        source.setGeoJson(FeatureCollection.fromFeatures(features))
    }

    private fun fitPreview() {
        val points = routes.flatten()
        if (points.size < 2) return
        val bounds = LatLngBounds.Builder().includes(points.map { LatLng(it.lat, it.lng) }).build()
        map?.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, stable.left + PADDING, stable.top + PADDING,
            (mapView?.width ?: 0) - stable.right + PADDING, (mapView?.height ?: 0) - stable.bottom + PADDING))
    }

    // Guidance

    /** Draws the guided route and follows the puck while a session runs; back to the idle map when it ends. */
    fun setGuiding(route: NavRoute?) {
        if (route == guided) return
        val started = guided == null && route != null
        guided = route
        routes = emptyList()
        drawRoutes()
        applyFrameCap()
        if (route == null) {
            loop?.cancel()
            loop = null
            map?.setPadding(0, 0, 0, 0)
            recenter()
        } else if (started) {
            following = true
            loop = scope.launch { drawFrames() }
        }
    }

    private suspend fun drawFrames() {
        val store = container.guidanceStore
        while (scope.isActive) {
            val route = guided
            val puck = store.samplePuck()
            if (route != null && puck != null) {
                style?.getSourceAs<GeoJsonSource>(PUCK_SOURCE)?.setGeoJson(Point.fromLngLat(puck.position.lng, puck.position.lat))
                if (following) follow(route, puck)
            }
            delay(1000L / if (cluster) CLUSTER_FPS else carFrameCap(gesturing, true, false))
        }
    }

    private fun follow(route: NavRoute, puck: PuckState) {
        val view = mapView ?: return
        val visible = stableHeight(view).toDouble()
        if (visible <= 0) return
        val mode = if (cluster) clusterCameraMode(container.navigationPreferencesStore.guidance.value.cameraMode) else CameraMode.Follow3d
        val target = frameCamera(FramingInput(route, puck, mode, BearingMode.LookAhead, travelModeAt(route, puck.s), visible))
        val top = stable.top
        val desired = top + target.focal * visible
        val bottom = (view.height - top - 2 * (desired - top)).toInt().coerceAtLeast(0)
        map?.setPadding(stable.left, top, view.width - stable.right, bottom)
        map?.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(LatLng(puck.position.lat, puck.position.lng)).zoom(target.zoom).tilt(target.pitch).bearing(target.bearing).build()))
    }

    private fun stableHeight(view: MapView) = if (stable.isEmpty) view.height else stable.height()

    // Moving the map

    val isFollowing get() = following

    fun zoom(by: Double) {
        leaveFollow()
        map?.animateCamera(CameraUpdateFactory.zoomBy(by))
    }

    private fun leaveFollow() {
        if (following) {
            following = false
            onFollowingChange(false)
        }
        resume?.cancel()
        resume = scope.launch {
            delay(RESUME_AFTER_MS)
            if (routes.isEmpty()) recenter()
        }
    }

    fun recenter() {
        resume?.cancel()
        val changed = !following
        following = true
        if (changed) onFollowingChange(true)
        if (guided != null) return
        val here = container.carPlanner.here ?: return
        map?.moveCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder()
            .target(LatLng(here.lat, here.lng)).zoom(IDLE_ZOOM).bearing(0.0).tilt(0.0).build()))
        style?.getSourceAs<GeoJsonSource>(PUCK_SOURCE)?.setGeoJson(Point.fromLngLat(here.lng, here.lat))
    }

    private companion object {
        const val ROUTE_SOURCE = "car-route"
        const val PUCK_SOURCE = "car-puck"
        const val OTHER_LAYER = "car-route-other"
        const val CASE_LAYER = "car-route-case"
        const val LINE_LAYER = "car-route-line"
        const val PUCK_LAYER = "car-puck"
        const val IDLE_ZOOM = 15.0
        const val PADDING = 48
        const val RESUME_AFTER_MS = 8_000L
        const val FLING_DAMPING = 8f
        const val FLING_MS = 300L
    }
}
