package app.parchment.components.map.engine

import android.content.Context
import android.graphics.PointF
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.components.map.MapCanvasState
import app.parchment.lib.about.Credits
import app.parchment.lib.about.MapAttribution
import app.parchment.lib.imagery.ImagerySource
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.camera.LOCATE_ZOOM
import app.parchment.lib.map.camera.LocateMove
import app.parchment.lib.map.camera.Padding
import app.parchment.lib.map.camera.locateMove
import app.parchment.services.system.lastKnownLocation
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.types.MapBounds
import dev.ressel.ResselMap
import dev.ressel.ResselView
import kotlin.math.cos
import kotlin.math.pow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

private const val OSM_ATTRIBUTION = """<a href="https://www.openstreetmap.org/copyright">© OpenStreetMap</a>"""
private const val TERRAIN_ATTRIBUTION = """<a href="https://mapterhorn.com/attribution">© Mapterhorn</a>"""
private const val STEP_SECONDS = 0.3
/** Seconds that leave the time of a flight to the engine. */
private const val OWN_TIME = 0.0
private const val EARTH_CIRCUMFERENCE = 40_075_016.686
private const val TILE_DP = 512.0

/** The app's calls in the library's terms: points for pixels, and seconds. */
internal class ResselMapEngine(private val view: ResselView, private val state: MapCanvasState, private val density: Float) : MapEngine {
    override var isReady by mutableStateOf(false)

    /** The satellite pictures the map lies on. */
    var imagery: List<ImagerySource> = emptyList()

    private var covered = Padding(0.0, 0.0, 0.0, 0.0)

    private val map: ResselMap? get() = view.map

    override val camera: MapCamera? get() = map?.camera()?.let(::readResselCamera)

    override val maxPitch: Double get() = MapCamera.MAX_PITCH

    /** Goes where [change] puts the camera; a move of the app's ends following. */
    private fun go(seconds: Double, change: (MapCamera) -> MapCamera) {
        val map = map ?: return
        val to = change(camera ?: return)
        map.release()
        state.isFollowingUser = false
        map.go(to.lng, to.lat, to.zoom, to.bearing, to.pitch, seconds)
    }

    override fun resetNorth() = go(STEP_SECONDS) { it.copy(bearing = 0.0, pitch = 0.0) }

    override fun orient(bearing: Double) = go(STEP_SECONDS) { it.copy(bearing = bearing) }

    override fun snapRotation(bearing: Double) = orient(bearing)

    override fun tilt(to: Double) = go(STEP_SECONDS) { it.copy(pitch = to) }

    override fun zoom(by: Double) = go(STEP_SECONDS) { it.copy(zoom = it.zoom + by) }

    override fun pan(from: PointF, to: PointF) {
        val a = coordinates(from) ?: return
        val b = coordinates(to) ?: return
        go(STEP_SECONDS) { it.copy(lat = it.lat + b.lat - a.lat, lng = it.lng + b.lng - a.lng) }
    }

    override fun jump(camera: MapCamera) {
        val map = map ?: return
        map.release()
        state.isFollowingUser = false
        map.jump(camera.lng, camera.lat, camera.zoom, camera.bearing, camera.pitch)
    }

    override fun jump(center: Coordinates, zoom: Double) {
        jump((camera ?: return).copy(lat = center.lat, lng = center.lng, zoom = zoom))
    }

    override fun fly(center: Coordinates, zoom: Double) = go(OWN_TIME) { it.copy(lat = center.lat, lng = center.lng, zoom = zoom) }

    override fun fly(camera: MapCamera) = go(OWN_TIME) { camera }

    override fun locate(context: Context) {
        val map = map ?: return
        state.locationShown = true
        // Following flies there by itself; only a jump has to come first.
        val at = lastKnownLocation(context)
        if (at != null && locateMove(state.locateSpeed, at.latitude, at.longitude) is LocateMove.Jump) jump(Coordinates(at.latitude, at.longitude), LOCATE_ZOOM)
        map.follow(OWN_PLACE, KEEP_BEARING, 0.5, LOCATE_ZOOM, Double.NaN, Double.NaN, Double.NaN)
        state.isFollowingUser = true
    }

    override fun setPadding(covered: Padding) = cover(covered, keep = true)

    private fun cover(covered: Padding, keep: Boolean) {
        if (covered == this.covered) return
        this.covered = covered
        map?.cover(covered.top.dp, covered.right.dp, covered.bottom.dp, covered.left.dp, keep, 0.0)
    }

    override fun fit(bounds: GeometryBounds, edges: Padding, covered: Padding, maxZoom: Double, durationMs: Int, flat: Boolean, north: Boolean) {
        val map = map ?: return
        val now = camera ?: return
        cover(covered, keep = true)
        // One margin all round, so the widest the app asks for inside the uncovered part.
        val margin = maxOf(edges.top - covered.top, edges.right - covered.right, edges.bottom - covered.bottom, edges.left - covered.left, 0.0).dp
        val bearing = if (north) 0.0 else now.bearing
        val pitch = if (flat) 0.0 else now.pitch
        val to = readResselCamera(map.frame(bounds.minLng, bounds.minLat, bounds.maxLng, bounds.maxLat, margin, maxZoom, bearing, pitch)) ?: return
        if (durationMs <= 0) jump(to) else go(durationMs / 1000.0) { to }
    }

    override fun setGuidanceCamera(camera: MapCamera, covered: Padding, move: CameraMove, durationMs: Int) {
        cover(covered, keep = false)
        if (move == CameraMove.Jump || durationMs <= 0) jump(camera) else go(durationMs / 1000.0) { camera }
    }

    override fun setGestures(scroll: Boolean, doubleTap: Boolean) {
        map?.setGestures(gesturesJson(scroll, doubleTap))
    }

    override fun screenPoint(of: Coordinates, behindGlobe: Boolean): PointF? =
        readResselPair(map?.screenPoint(of.lng, of.lat))?.let { (x, y) -> PointF((x * density).toFloat(), (y * density).toFloat()) }

    override fun screenPoints(of: List<Coordinates>): List<PointF?> {
        if (of.isEmpty()) return emptyList()
        val found = readResselPairs(map?.screenPoints(of.flatMap { listOf(it.lng, it.lat) }.toDoubleArray()))
        return of.indices.map { i -> found.getOrNull(i)?.let { (x, y) -> PointF((x * density).toFloat(), (y * density).toFloat()) } }
    }

    override fun coordinates(at: PointF): Coordinates? = readResselPosition(map?.groundAt(at.x.dp, at.y.dp))

    override fun metersPerPixel(lat: Double): Double? =
        camera?.let { EARTH_CIRCUMFERENCE * cos(Math.toRadians(lat)) / (TILE_DP * 2.0.pow(it.zoom)) }

    override fun attributions(): List<MapAttribution> = Credits.mapAttributions(
        meshCredits = map?.credits().orEmpty().lines().filter(String::isNotBlank),
        sourceAttributions = listOf(OSM_ATTRIBUTION, TERRAIN_ATTRIBUTION) +
            imagery.mapNotNull { (it.source["attribution"] as? JsonPrimitive)?.contentOrNull },
    )

    override fun visibleBounds(): MapBounds? {
        val corners = readResselOutline(map?.visibleArea()).ifEmpty { return null }
        return MapBounds(corners.maxOf { it.lat }, corners.minOf { it.lat }, corners.maxOf { it.lng }, corners.minOf { it.lng })
    }

    private val Double.dp get() = this / density
    private val Float.dp get() = (this / density).toDouble()

    private companion object {
        const val OWN_PLACE = -1L
        const val KEEP_BEARING = 2L
    }
}
