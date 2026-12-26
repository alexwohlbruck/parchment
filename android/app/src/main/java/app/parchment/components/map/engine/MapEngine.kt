package app.parchment.components.map.engine

import android.content.Context
import android.graphics.PointF
import app.parchment.lib.about.MapAttribution
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.camera.Padding
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.types.MapBounds

/** How the camera gets to a place. */
enum class CameraMove { Jump, Ease, Fly }

/**
 * What [app.parchment.components.map.MapCanvasState] asks of the engine that draws the map, as iOS's `MapEngine`
 * does; no type of an engine's own library appears here. Points and paddings are in pixels of the map view.
 */
interface MapEngine {
    /** Whether the map draws its style, so a view may frame something on it. Read in composition. */
    val isReady: Boolean

    /** The camera as it is, or null before there is one. */
    val camera: MapCamera?
    val maxPitch: Double

    /** Turns the map north up and flat. */
    fun resetNorth()

    /** Turns to [bearing], keeping the pitch. */
    fun orient(bearing: Double)

    /** Settles a finished rotation on [bearing]. */
    fun snapRotation(bearing: Double)

    /** Animates to a pitch, keeping the bearing. */
    fun tilt(to: Double)

    /** Zooms by levels about the visible centre. */
    fun zoom(by: Double)

    /** Moves the camera by the ground between two points of the view. */
    fun pan(from: PointF, to: PointF)

    /** Puts the camera at [camera] at once, every field. */
    fun jump(camera: MapCamera)

    /** Centres on [center] at [zoom] at once, keeping the bearing and pitch. */
    fun jump(center: Coordinates, zoom: Double)

    /** Flies to [center] at [zoom], keeping the bearing, pitch and padding. */
    fun fly(center: Coordinates, zoom: Double)

    /** Flies to [camera], every field. */
    fun fly(camera: MapCamera)

    /** Moves to the user's position and follows it. Requires location permission. */
    fun locate(context: Context)

    /** The parts of the view the app covers, which the camera centres beside. */
    fun setPadding(covered: Padding)

    /** Fits [bounds] inside [edges], no closer than [maxZoom], with the view covered by [covered]. */
    fun fit(bounds: GeometryBounds, edges: Padding, covered: Padding, maxZoom: Double, durationMs: Int, flat: Boolean, north: Boolean)

    /** Puts the camera where guidance's frame says, with the view covered by [covered]. */
    fun setGuidanceCamera(camera: MapCamera, covered: Padding, move: CameraMove, durationMs: Int)

    /** Turns the one-finger pan and the double-tap zoom on or off. */
    fun setGestures(scroll: Boolean, doubleTap: Boolean)

    /** Where [of] is on the view; null behind the globe, unless [behindGlobe] asks for it anyway. */
    fun screenPoint(of: Coordinates, behindGlobe: Boolean = false): PointF?

    /** [screenPoint] of each, in one question where the engine draws on a thread of its own. */
    fun screenPoints(of: List<Coordinates>): List<PointF?> = of.map { screenPoint(it) }

    fun coordinates(at: PointF): Coordinates?

    fun metersPerPixel(lat: Double): Double?

    /** The box around all the view shows. */
    fun visibleBounds(): MapBounds?

    /** Whom the drawn map credits, for About. */
    fun attributions(): List<MapAttribution>
}
