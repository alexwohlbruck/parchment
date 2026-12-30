package app.parchment.components.map.engine

import android.content.Context
import android.os.Handler
import android.os.Looper
import app.parchment.AppContainer
import app.parchment.components.car.CarRenderer
import app.parchment.components.map.nativeRoads
import app.parchment.components.map.nativeMotorLanes
import app.parchment.lib.guidance.NavRoute
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.car.RoamRoads
import app.parchment.lib.map.Map3d
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.lib.place.TappedPoi
import app.parchment.types.Coordinates
import dev.ressel.ResselApp
import dev.ressel.ResselMap
import dev.ressel.ResselSetup
import dev.ressel.ResselView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.Locale

internal fun carRenderer(context: Context, container: AppContainer, cluster: Boolean, ready: () -> Unit, failed: () -> Unit): CarRenderer? =
    resselEngine?.let { ResselCar(context, container, cluster, ready, failed) }

private class ResselCar(context: Context, private val container: AppContainer, cluster: Boolean, ready: () -> Unit, failed: () -> Unit) : CarRenderer {
    private val network = ResselNetwork(container.mapHttpClient)
    private val main = Handler(Looper.getMainLooper())
    private var closed = false
    private val scale = context.resources.displayMetrics.density.toDouble()
    private val setup = ResselSetup(
        tiles = container.serverStore.selected.value.trimEnd('/') + "/proxy/barrelman",
        terrain = TERRAIN_ROOT,
        cache = File(context.cacheDir, if (cluster) "ressel-cluster" else "ressel-car").path,
    )
    override val view = ResselView(context, setup, object : ResselApp {
        override fun fetch(map: ResselMap, id: Long, own: Boolean, url: String) = network.fetch(map, id, url)
        override fun cancel(id: Long) = network.cancel(id)
        override fun event(name: String, about: String) {
            if (name == "failed") main.post { if (!closed) failed() }
        }
    })
    private val map get() = view.map
    private var traveller: Traveller? = null
    private var previewCount = 0
    private var guiding = false
    override val zoom get() = readResselCamera(map?.camera())?.zoom

    init {
        view.whenOpen {
            if (closed) return@whenOpen
            traveller = Traveller(it)
            it.paceRoads()
            it.setLanguage("${Locale.getDefault().language},local")
            ready()
        }
        main.postDelayed({ if (!closed && map == null) failed() }, 20_000)
    }

    override fun close() {
        closed = true
        main.removeCallbacksAndMessages(null)
        view.close()
        network.close()
    }
    private val pictures by lazy { ResselPictures(requireNotNull(map), scale.toFloat()) }
    private val renderer by lazy { app.parchment.components.map.MarkerRenderer(view.context) }
    override fun saved(places: List<app.parchment.lib.layers.SavedPlace>, dark: Boolean) {
        val engine = map ?: return
        val things = savedThings(places, dark, pictures, renderer).toString()
        for ((name, look) in listOf(SAVED_OVERLAY to savedDotLook(dark), "$SAVED_OVERLAY-glyphs" to savedGlyphLook())) {
            if (places.isEmpty()) engine.closeOverlay(name)
            else {
                engine.openOverlay(name, look.toString())
                engine.setOverlay(name, things)
            }
        }
    }
    private var appliedFps = 0
    override fun pace(fps: Int) {
        val engine = map ?: return
        if (appliedFps == fps) return
        appliedFps = fps
        engine.setPace(fps.toDouble(), Double.NaN, Double.NaN, Double.NaN, Double.NaN)
    }
    override fun show(visible: Boolean) { map?.show(visible) }
    override fun style(variant: MapStyleVariant, imagery: List<ImagerySource>, layers: Map3d, labels: LabelSettings) {
        val engine = map ?: return
        engine.demoTheme(variant.mapStyle, variant.flavor == "dark")
        engine.setGround(groundJson(imagery))
        engine.setTerrain(layers.terrain)
        engine.indoorMaps(container.mapStore.settings.value.indoorMaps)
        engine.setShadows(layers.shadows != ShadowMode.Off)
        engine.showParts(partsJson(labels, layers.buildings, layers.objects, false, guiding))
    }

    private var lastPadding: IntArray? = null
    override fun camera(camera: MapCamera, padding: IntArray) {
        val engine = map ?: return
        if (!padding.contentEquals(lastPadding)) {
            val (left, top, right, bottom) = padding
            engine.cover(top / scale, right / scale, bottom / scale, left / scale, false, 0.0)
            lastPadding = padding
        }
        val bearing = if (guiding) {
            app.parchment.lib.car.resselFollowBearing(camera.bearing, camera.pitch, view.height, padding)
        } else camera.bearing
        engine.jump(camera.lng, camera.lat, camera.zoom, bearing, camera.pitch)
    }

    override fun fit(points: List<Coordinates>, padding: IntArray) {
        val engine = map ?: return
        if (points.size < 2) return
        val path = DoubleArray(points.size * 2) { i -> if (i % 2 == 0) points[i / 2].lng else points[i / 2].lat }
        val (left, top, right, bottom) = padding
        val margins = doubleArrayOf(top / scale, right / scale, bottom / scale, left / scale)
        engine.cover(0.0, 0.0, 0.0, 0.0, false, 0.0)
        lastPadding = null
        val to = readResselCamera(engine.framePlaces(path, margins, 18.0, 0.0, 0.0)) ?: return
        engine.jump(to.lng, to.lat, to.zoom, 0.0, 0.0)
    }

    override fun pan(dx: Double, dy: Double) {
        val x = view.width / (2 * scale)
        val y = view.height / (2 * scale)
        map?.pan(x, y, x + dx / scale, y + dy / scale)
    }
    override fun zoomBy(levels: Double) { map?.zoomAt(view.width / (2 * scale), view.height / (2 * scale), levels) }
    override suspend fun roads(at: Coordinates): RoamRoads {
        val engine = map ?: return RoamRoads()
        // Resolve the view on the main thread, then read its loaded tiles and decode the lines off it.
        return withContext(Dispatchers.Default) {
            val roads = nativeRoads(at) { layer, bounds ->
                engine.features("basemap", layer, bounds, """["==",["geometry-type"],"LineString"]""", 1024L)
            }
            val lanes = if (roads.isEmpty()) emptyList() else nativeMotorLanes(at) { bounds ->
                engine.features("streets", "motor_lanes", bounds, "", 1024L)
            }
            RoamRoads(roads, lanes)
        }
    }

    override fun poi(x: Float, y: Float): Pair<TappedPoi, Coordinates>? {
        val engine = map ?: return null
        val at = engine.groundAt(x / scale, y / scale)
        val hits = engine.hits(x / scale, y / scale, 12.0)
        val event = readResselEvents("""[{"type":"tap","screen":{"x":0,"y":0},"at":$at,"hits":$hits}]""").firstOrNull() as? ResselEvent.Tap ?: return null
        return (event.poi ?: return null) to (event.poiAt ?: event.at)
    }

    override fun preview(routes: List<List<Coordinates>>, selected: Int) {
        val engine = map ?: return
        repeat(previewCount) { engine.dropRoute(100L + it) }
        previewCount = routes.size
        routes.forEachIndexed { index, points ->
            if (points.size >= 2) engine.putRoute(100L + index, buildJsonObject {
                put("path", JsonArray(points.map(::position)))
                put("opacity", if (index == selected) 1.0 else 0.55)
                put("order", if (index == selected) 0 else -1)
            }.toString())
        }
    }
    override fun guide(route: NavRoute?) {
        traveller?.clear()
        map?.hidePlace()
        guiding = route != null
        // Guidance can end without a style reload. Release the temporary detail mode immediately.
        map?.showParts("""{"navigationRoads":$guiding}""")
        val line = route?.takeIf { it.points.size > 1 }
        traveller?.hasLine = line != null
        if (line == null) map?.dropRoute(1L) else map?.putRoute(1L, guidanceJson(line))
    }
    override fun progress(metres: Double) { if (traveller?.hasLine == true) map?.setProgress(1L, metres) }
    override fun draw(choice: VehicleChoice, puck: PuckState, position: Coordinates, heading: Double?) {
        traveller?.draw(choice, puck, position, heading)
    }
    override fun locate(at: Coordinates?) {
        if (at == null) return
        map?.showPlace(false, 0x007affffL, WHITE, false)
        map?.placePose(at.lng, at.lat, 0.0, -1, 0.0)
    }
}
