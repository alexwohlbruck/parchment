package app.parchment.components.map

import app.parchment.components.shell.LaunchSplash
import app.parchment.components.shell.LaunchTiming
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import app.parchment.components.map.controls.AttributionControl
import app.parchment.components.map.engine.CameraMove
import app.parchment.components.map.engine.MapEngine
import app.parchment.components.map.engine.MapLibreEngine
import app.parchment.components.map.engine.MapScene
import app.parchment.components.map.engine.resselEngine
import app.parchment.components.sheet.rememberFloatingCard
import androidx.compose.ui.platform.LocalDensity
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.components.map.markers.LiveFamily
import app.parchment.components.map.portolan.TransitNetworkWishes
import app.parchment.components.map.markers.LiveMark
import app.parchment.components.map.markers.UserLocationDotEffect
import app.parchment.components.map.markers.liveMarkAt
import app.parchment.lib.directions.RouteProfileType
import android.content.Context
import android.graphics.PointF
import android.util.Log
import android.app.ActivityManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import app.parchment.lib.map.FrameStatsWindow
import app.parchment.lib.map.GuidedMove
import app.parchment.lib.map.SourceUpdateWindow
import app.parchment.lib.map.replayCameraTrace
import app.parchment.lib.map.startCameraRecording
import android.app.Activity
import app.parchment.BuildConfig
import java.io.File
import app.parchment.lib.map.RenderQuality
import app.parchment.lib.map.antialiasingSamples
import app.parchment.lib.map.ThermalTier
import app.parchment.lib.map.isLowEndDevice
import app.parchment.lib.map.mapPlacementIntervalMs
import app.parchment.lib.map.mapRenderQuality
import app.parchment.lib.map.lowered
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.lib.map.thermalTierOf
import android.view.HapticFeedbackConstants
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import app.parchment.lib.map.interaction.placementModeFor
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.parchment.lib.transit.portolan.StopService
import app.parchment.lib.streetview.Pegman
import app.parchment.components.map.streetview.PegmanEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import app.parchment.components.map.accessibility.rememberMapSemantics
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.map.camera.Padding
import app.parchment.lib.map.camera.Rect
import app.parchment.lib.map.camera.calculateFitPadding
import app.parchment.lib.map.camera.ClipPlanes
import app.parchment.types.MapBounds
import app.parchment.stores.search.SearchMap
import app.parchment.types.Bookmark
import app.parchment.types.Place
import app.parchment.lib.place.TappedPoi
import app.parchment.types.Coordinates
import app.parchment.types.GeometryBounds
import app.parchment.lib.map.MapCamera
import app.parchment.lib.imagery.ImagerySource
import app.parchment.services.map.MapLibreStart
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.lib.map.MapEngineId
import app.parchment.lib.mapstyle.LabelSettings
import app.parchment.lib.map.MapOrientation
import app.parchment.lib.map.dragOrientation
import app.parchment.lib.map.mapFrameCap
import app.parchment.lib.map.camera.BUILDING_ROOF_EDGE_LAYER
import app.parchment.lib.map.camera.ORTHO_FOV
import app.parchment.lib.map.camera.globeRendersAt
import app.parchment.lib.map.camera.isTopDown
import app.parchment.lib.map.camera.LocateFlySpeed
import app.parchment.lib.map.camera.locateMove
import org.maplibre.android.gestures.RotateGestureDetector
import app.parchment.lib.map.camera.planClipPlanes
import app.parchment.lib.map.camera.roofEdgeOpacity
import app.parchment.LocalAppContainer
import app.parchment.components.map.look.MapLook
import app.parchment.components.map.look.applyLayerVisibility
import app.parchment.lib.mapglobe.GlobeSkySettings
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.mapstyle.MapControls
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.GlobeSkyOptions
import app.parchment.components.map.markers.GuidancePuck
import app.parchment.lib.guidance.PuckState
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.guidance.DeckProfile
import app.parchment.lib.guidance.RouteSpan
import app.parchment.lib.guidance.liftAt
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.NearFarZ
import org.maplibre.android.maps.Style
import org.maplibre.android.maps.TerrainLoadMode
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

private const val USER_DOT_HIT_DP = 30f
private const val TILT_EPSILON_DEG = 0.5f
private const val DEFAULT_FIT_DURATION_MS = 1_000
private const val SURFACE_NUDGE_MS = 250L

/**
 * A style for the canvas, the terrain and collision settings it ships with, and the colour its terrain hazes
 * into at the horizon. [hdRoads] and [deckPieces] are what it was built with: lane-level roads, and detail
 * tiles that carry the bridge decks. [standard] is false for the Hybrid and Aerial basemaps.
 * [dayNightDrawnAt] is the moment its day/night image shows, when it draws one. [globe] is its projection.
 */
class MapCanvasStyle(
    val json: String,
    val controls: MapControls,
    val fogColor: Int?,
    val hdRoads: Boolean = true,
    val deckPieces: Boolean = false,
    val standard: Boolean = true,
    val dayNightDrawnAt: Long? = null,
    val clickableLayers: List<String> = emptyList(),
    val flavor: String = "light",
    val mapStyle: String = "",
    val globe: Boolean = false,
)

internal class LoadedStyle(val style: Style, val source: MapCanvasStyle)

/**
 * The one handle the rest of the app has on the map engine. [initialCamera] is read once, when the
 * engine is ready, so it can come from storage that loads after the first composition.
 */
@Stable
class MapCanvasState(internal val initialCamera: () -> MapCamera) : SearchMap {
    /** The engine that draws the map, or null before one is up. */
    internal var engine: MapEngine? by mutableStateOf(null)

    /** MapLibre's map, for the layers only it draws; null while another engine draws. */
    internal var map: MapLibreMap? by mutableStateOf(null)
    internal var planView: PlanViewProjection? = null
    internal var look: MapLook? = null
    internal var loadedStyle: LoadedStyle? by mutableStateOf(null)
    internal var clickableLayers: List<String> = emptyList()

    var bearing by mutableFloatStateOf(0f)
        internal set

    val isStyleLoaded: Boolean get() = engine?.isReady == true

    var pitch by mutableFloatStateOf(0f)
        internal set

    /** Open views that draw on MapLibre only; see [NeedsMapLibre]. */
    internal var mapLibreViews by mutableIntStateOf(0)

    /** Whether something is open that only MapLibre draws; it takes over until that closes. */
    internal val needsMapLibre: Boolean
        get() = mapLibreViews > 0 || guidance != null || timeline != null || pegman != null ||
            canvasDrawings.any { (key, canvases) -> key != CanvasRenderKey.MAP && canvases.isNotEmpty() }

    /** Turned off north or tilted off flat, past the web's `TILT_EPSILON_DEG`. */
    val isRotatedOrPitched: Boolean get() = abs(bearing) > TILT_EPSILON_DEG || abs(pitch) > TILT_EPSILON_DEG

    var isFollowingUser by mutableStateOf(false)
        internal set

    /** Whether the location component is drawing the traveller, so the dot's look can be applied. */
    var locationShown by mutableStateOf(false)
        internal set

    /** True from a camera move's start until the map comes to rest. */
    var isMoving by mutableStateOf(false)
        internal set

    var buildings3d by mutableStateOf(true)
        internal set

    /** Pixels of map hidden under UI at the bottom edge; keeps the attribution in view. */
    var bottomInset by mutableIntStateOf(0)

    /** Pixels a sheet covers at the bottom, which the camera centres above. */
    var bottomPadding by mutableIntStateOf(0)

    /** Pixels the wide layout's rail and side panel cover at the start edge, which the camera centres beside. */
    var startPadding by mutableIntStateOf(0)

    /** Pixels the guidance dash's column covers at the start edge (24e), which guidance cameras and fits frame beside. */
    var guidanceStartPadding by mutableIntStateOf(0)

    /** Pixels the desktop sidebar and panel always cover at the start edge (24g), which the attribution sits past. */
    var shellStartPadding by mutableIntStateOf(0)

    /** Whether the map is up with its first camera and the open view's sheet or panel has settled over it, for framing. */
    val framingReady: Boolean get() = engine != null && contentSheetAtRest && (bottomPadding > 0 || startPadding > 0)

    /** The start padding as a left edge, in pixels. */
    private val leftPadding: Int get() = if (isRtl) 0 else maxOf(startPadding, guidanceStartPadding)

    /** The start padding as a right edge, in pixels. */
    private val rightPadding: Int get() = if (isRtl) maxOf(startPadding, guidanceStartPadding) else 0

    internal var isRtl = false

    /** What the app covers of the view, which the camera centres beside. */
    private fun covered(top: Double = 0.0, bottom: Double = bottomPadding.toDouble()) = Padding(top, rightPadding.toDouble(), bottom, leftPadding.toDouble())

    private val coverings = mutableStateMapOf<Any, Int>()

    /** The most any full-screen view reports covering at the bottom, in pixels; the map screen pads by it. */
    val coveredBottom: Int get() = coverings.values.maxOrNull() ?: 0

    /** Reports [pixels] of the map's bottom covered by [owner]'s UI, until [uncover]. See [coversMapBottom]. */
    fun cover(owner: Any, pixels: Int) {
        if (coverings[owner] != pixels) coverings[owner] = pixels
    }

    fun uncover(owner: Any) {
        coverings.remove(owner)
    }

    private val endCoverings = mutableStateMapOf<Any, Int>()

    /** Pixels the map's own buttons take along the end edge, which fits keep a route clear of. */
    val controlsEnd: Int get() = endCoverings.values.maxOrNull() ?: 0

    fun coverEnd(owner: Any, pixels: Int) {
        if (endCoverings[owner] != pixels) endCoverings[owner] = pixels
    }

    fun uncoverEnd(owner: Any) {
        endCoverings.remove(owner)
    }

    /** While true, the basemap's places and transit labels, recents and saved places stand down, as Google Maps quiets them while navigating. */
    var quietBasemap by mutableStateOf(false)

    /** The map view's size in pixels, once laid out. */
    var size: Pair<Double, Double>? = null
        internal set

    /** Whether the content sheet is open and resting at a detent, so the padding under it is final. */
    var contentSheetAtRest by mutableStateOf(false)

    /** The open place's pin and outline, redrawn on every style load. */
    var selection by mutableStateOf<MapSelection?>(null)

    /** Counts camera moves, so anything placed over the map can follow it. */
    var cameraMoves by mutableIntStateOf(0)
        internal set

    /** True when the move that last came to rest included the user's own gesture, not only the app's. */
    var lastMoveByUser = false
        internal set
    internal var gestureSinceIdle = false

    /** Counts the times the camera came to rest. */
    var cameraIdles by mutableIntStateOf(0)
        internal set

    /** The search results drawn as badges, or null when none show. */
    var searchResults by mutableStateOf<List<Place>?>(null)

    /** Called with a place id when a search result's badge is tapped. */
    var onSearchResultTap: ((String) -> Unit)? = null

    /** Each drawn family of live marks' tap handler, called with the tapped mark's id. */
    internal val liveMarkTaps = mutableMapOf<LiveFamily, (String) -> Unit>()

    /** The live marks on the map, for an engine that draws them itself. */
    internal val liveMarks = mutableStateMapOf<LiveFamily, List<LiveMark>>()

    internal var density = 1f

    /** Re-frames the open place, as opening it did. */
    var returnToSelection: (() -> Unit)? by mutableStateOf(null)

    /** Where [point] is on the map view, in pixels; null while it's behind the globe. */
    fun screenLocation(point: Coordinates): Pair<Float, Float>? = engine?.screenPoint(point)?.let { it.x to it.y }

    /** [screenLocation] of each. Asking one by one would hold the main thread every time. */
    fun screenLocations(points: List<Coordinates>): List<Pair<Float, Float>?> =
        engine?.screenPoints(points)?.map { at -> at?.let { it.x to it.y } } ?: points.map { null }

    /** Metres one screen point spans at [lat], or null before the map is up. */
    fun metersPerPixel(lat: Double): Double? = engine?.metersPerPixel(lat)

    /** Where [x], [y] on the map view falls, or null before the map is up. */
    fun coordinatesAt(x: Float, y: Float): Coordinates? = engine?.coordinates(PointF(x, y))

    /** A map tool's claim on single taps, ahead of everything under them, with where the tap was on the view. */
    var onToolTap: ((Coordinates, PointF) -> Unit)? = null

    /** Each gesture's first touch, and whether a mouse made it. */
    var onGestureStart: ((byMouse: Boolean) -> Unit)? = null

    /** How a point goes down after the latest gesture: aimed with the crosshair by touch, tapped by a mouse. */
    var placement by mutableStateOf(placementModeFor(null))
        internal set

    /** Called for a single tap on a basemap POI, once a double tap is ruled out. */
    var onPoiTap: ((TappedPoi, Coordinates) -> Unit)? = null

    /** While set, a single tap goes here instead of opening a place: the POI under it, if any, and where it landed. */
    var onMapTap: ((TappedPoi?, Coordinates) -> Unit)? = null

    /** Asked before search results, saved places and POIs (after [onMapTap]); true when it took the tap at that screen point. */
    var onPriorityTap: ((PointF) -> Boolean)? = null

    /** The trip and stops Directions draws, or null when it draws none. */
    var directions by mutableStateOf<DirectionsDrawing?>(null)

    /** How the trip page colours each segment of the drawn trip; a segment missing here draws in its mode or line colour. */
    var tripProfiles by mutableStateOf<Map<Int, RouteProfileType>>(emptyMap())

    /** The instruction, as segment and instruction index, whose point grows while its row is pressed. */
    var highlightedInstruction by mutableStateOf<Pair<Int, Int>?>(null)

    /** The route guidance or its preview follows; while set, Directions' trip lines stay hidden. */
    var guidance by mutableStateOf<GuidanceDrawing?>(null)

    /** The guided route's height over the ground along its bridge decks, for the puck. */
    internal var deckProfile: DeckProfile? = null

    /** Where the decks lay the guided route, so the flat line leaves those stretches undrawn. */
    internal var deckHidden by mutableStateOf<List<RouteSpan>>(emptyList())

    /** Metres the guided route runs above the ground at route distance [s], on a bridge deck. */
    fun deckLiftAt(s: Double): Double = liftAt(deckProfile, s)

    /** Another way to finish the guided segment, drawn faded while it's offered. */
    var alternativeLine by mutableStateOf<List<Coordinates>?>(null)

    /** Draws the navigation disc at a pose, or hides it with null. Null while no guidance route is drawn. */
    var showGuidancePuck: ((app.parchment.components.map.markers.NavigationPose?) -> Unit)? = null
        internal set

    private var puck: GuidancePuck? = null

    private fun puck(): GuidancePuck? {
        val map = map ?: return null
        return puck?.takeIf { it.map === map } ?: GuidancePuck(map) { showGuidancePuck?.invoke(it) }.also { puck = it }
    }

    /** Draws the traveller at [at], turned to [facing], as [choice] asks; [lift] metres above the ground on a deck. */
    fun drawGuidancePuck(choice: VehicleChoice, puck: PuckState, at: Coordinates, facing: Double?, lift: Double) =
        puck()?.draw(choice, puck, at, facing, lift)

    fun clearVehiclePuck() {
        puck?.clearVehicle()
    }

    /** Called when a pan, pinch or rotate starts, which frees the guidance camera. */
    var onUserGesture: (() -> Unit)? = null

    internal val guidedMove = GuidedMove()

    /** Places the camera at once, the puck at [focalY] pixels from the top of the map view (`frameCamera`'s focal point). */
    fun placeGuidanceCamera(center: Coordinates, zoom: Double, pitch: Double, bearing: Double, focalY: Double) {
        val covered = focalPadding(focalY) ?: return
        guidedMove.jumped(SystemClock.uptimeMillis())
        engine?.setGuidanceCamera(MapCamera(center.lat, center.lng, zoom, bearing, pitch), covered, CameraMove.Jump, 0)
    }

    /** As [placeGuidanceCamera], eased over [durationMs]. */
    fun easeGuidanceCamera(center: Coordinates, zoom: Double, pitch: Double, bearing: Double, focalY: Double, durationMs: Int) {
        val covered = focalPadding(focalY) ?: return
        engine?.setGuidanceCamera(MapCamera(center.lat, center.lng, zoom, bearing, pitch), covered, CameraMove.Ease, durationMs)
    }

    private fun focalPadding(focalY: Double): Padding? {
        val height = size?.second ?: return null
        return covered(top = maxOf(0.0, 2 * focalY - height), bottom = maxOf(0.0, height - 2 * focalY))
    }

    /** Flies to [center] with the given framing over [durationMs]. */
    fun flyGuidanceCamera(center: Coordinates, zoom: Double, pitch: Double, bearing: Double, durationMs: Int) {
        engine?.setGuidanceCamera(MapCamera(center.lat, center.lng, zoom, bearing, pitch), covered(), CameraMove.Fly, durationMs)
    }

    /** A saved route's line, while its page is open. */
    var routeLine by mutableStateOf<RouteLineDrawing?>(null)
    /** Counts route line redraws, so layers that sit among the line's layers can restack after them. */
    var routeLinesDrawn by mutableIntStateOf(0)

    /** The open Timeline's trips and stops. */
    var timeline by mutableStateOf<app.parchment.lib.timeline.TimelineDrawing?>(null)

    /** The open line page's line and stops. */
    var transitLine by mutableStateOf<TransitLineDrawing?>(null)

    /** Street view's position and view cone (`setPegman`), or null while it's closed. */
    var pegman by mutableStateOf<Pegman?>(null)

    /** A tap on a Street imagery photo dot, asked after POIs find nothing; true when it took the tap. */
    var onPhotoDotTap: ((PointF) -> Boolean)? = null

    /** While street view is open, the map answers only photo dots, so the inset can't navigate away. */
    var photoDotsOnly by mutableStateOf(false)

    /** The transit network to show, for an engine that draws it by itself; null while its layer is off. */
    internal var transitNetwork by mutableStateOf<TransitNetworkWishes?>(null)

    /** The transit network draws the open line and its stations itself, so the line page's overlay stands down. */
    var networkDrawsLine by mutableStateOf(false)

    /** The lines departure boards say are running, per bare stop id, by the view that read them (`setStopService`). */
    val stopService = mutableStateMapOf<String, StopService>()

    /** Live vehicles on a line page or a transit trip (15d). */
    var transitVehicles by mutableStateOf<VehicleDrawing?>(null)

    /** Called when a stop's marker is dragged to a new point. */
    var onStopDragged: ((Int, Coordinates) -> Unit)? = null

    /** A long press off a trip stop, or a mouse's secondary click: the point, where it is on the view, and whether a mouse started it. */
    var onContextMenu: ((point: Coordinates, screen: PointF, pointer: Boolean) -> Unit)? = null

    /** Asked first on every map tap; true when it took the tap, as an open menu does to close. */
    var onDismissTap: (() -> Boolean)? = null

    /** The pin a long press drops, while its menu is open. */
    var contextPin by mutableStateOf<ContextPin?>(null)

    /** TalkBack actions on the map itself. */
    var accessibilityActions by mutableStateOf<List<CustomAccessibilityAction>>(emptyList())

    /** The centre of the map above the content sheet, and where it is on the view. */
    fun visibleCenter(): Pair<Coordinates, PointF>? {
        val (width, height) = size ?: return null
        val screen = PointF((leftPadding + (width - leftPadding - rightPadding) / 2).toFloat(), ((height - bottomPadding) / 2).toFloat())
        return engine?.coordinates(screen)?.let { it to screen }
    }
    /** A saved place's dot or an open collection's marker was tapped. */
    var onSavedPlaceTap: ((Bookmark) -> Unit)? = null

    /** A recent place's marker was tapped, by its place id. */
    var onRecentPlaceTap: ((String) -> Unit)? = null

    /** A tap on the location dot, which opens My location (`user-location-layer.ts`). */
    var onUserDotTap: (() -> Unit)? = null

    /** The location dot, when it's on the map and within a finger of [screen]. */
    internal fun userDotAt(screen: PointF, density: Float): Boolean {
        val map = map ?: return false
        val component = map.locationComponent
        if (!component.isLocationComponentActivated || !component.isLocationComponentEnabled) return false
        val location = component.lastKnownLocation ?: return false
        val dot = map.projection.toScreenLocation(LatLng(location.latitude, location.longitude))
        return hypot(dot.x - screen.x, dot.y - screen.y) <= USER_DOT_HIT_DP * density
    }

    /** The canvases each renderer draws ([CanvasRenderKey]), bottom first. */
    var canvasDrawings by mutableStateOf<Map<String, List<app.parchment.lib.canvas.render.RenderableCanvas>>>(emptyMap())

    fun drawCanvases(key: String, canvases: List<app.parchment.lib.canvas.render.RenderableCanvas>) {
        if (canvasDrawings[key] != canvases) canvasDrawings = canvasDrawings + (key to canvases)
    }

    /**
     * What an open view draws over the map and under the sheets (the canvas editor's marks in progress, handles, tool bar
     * and legend), given the top of the sheet in pixels.
     */
    var mapOverlay by mutableStateOf<(@Composable (sheetTop: () -> Float) -> Unit)?>(null)

    /** Whether the phone's bottom corner controls move up under the compass, clearing something floating above the sheet. */
    var controlsAtTop by mutableStateOf(false)

    /** Each raw touch on the map, seen before its gestures and never taken from them. */
    var touchObserver: ((android.view.MotionEvent) -> Unit)? = null

    /** While set, a single tap goes here before anything under it; true when it took the tap at that screen point. */
    var onCanvasTap: ((Coordinates, PointF) -> Boolean)? = null

    /** A long press for the canvas editor, before the map menu; true when it took the press. */
    var onCanvasLongPress: ((Coordinates, PointF) -> Boolean)? = null

    /** The rendered features under a 48 dp box around [screen] in layers whose id starts with [prefix], topmost first. */
    fun featuresAt(screen: PointF, prefix: String, boxDp: Float = 48f): List<org.maplibre.geojson.Feature> {
        val map = map ?: return emptyList()
        val style = map.style ?: return emptyList()
        val ids = style.layers.map { it.id }.filter { it.startsWith(prefix) }
        if (ids.isEmpty()) return emptyList()
        val half = boxDp * density / 2
        return map.queryRenderedFeatures(android.graphics.RectF(screen.x - half, screen.y - half, screen.x + half, screen.y + half), *ids.toTypedArray())
    }

    /** The rendered features under [screen] with the id of the layer that drew each, topmost first. */
    fun layeredFeaturesAt(screen: PointF, prefix: String, boxDp: Float = 48f): List<Pair<String, org.maplibre.geojson.Feature>> {
        val map = map ?: return emptyList()
        val style = map.style ?: return emptyList()
        val ids = style.layers.map { it.id }.filter { it.startsWith(prefix) }.asReversed()
        val half = boxDp * density / 2
        val box = android.graphics.RectF(screen.x - half, screen.y - half, screen.x + half, screen.y + half)
        return ids.flatMap { id -> map.queryRenderedFeatures(box, id).map { id to it } }
    }

    /** The camera as a canvas saves it. */
    fun currentCamera(): MapCamera? = engine?.camera

    /** Flies to [camera] (`flyTo` with every field). */
    fun flyTo(camera: MapCamera) {
        engine?.fly(camera)
    }

    /** The zoom now, or null before the map is up. */
    val zoom: Double? get() = engine?.camera?.zoom

    /** Turns the map's own one-finger pan and its double-tap zoom on or off, for drawing. */
    fun setGestures(scroll: Boolean, doubleTap: Boolean) {
        engine?.setGestures(scroll, doubleTap)
    }

    /** What the saved-place layers drew, by feature id. */
    internal var savedPlaceLookup: Map<String, Bookmark> = emptyMap()

    /** The map's centre, above any sheet. */
    override fun center(): Coordinates? = engine?.camera?.let { Coordinates(it.lat, it.lng) }

    /** The box around the area the sheet leaves visible; the whole map when that isn't known. */
    override fun visibleBounds(): MapBounds? {
        val engine = engine ?: return null
        val (width, height) = size ?: return engine.visibleBounds()
        val bottom = (height - bottomPadding).coerceAtLeast(1.0)
        val left = leftPadding.toDouble()
        val right = (width - rightPadding).coerceAtLeast(left + 1)
        val corners = listOf(left to 0.0, right to 0.0, left to bottom, right to bottom)
            .map { (x, y) -> engine.coordinates(PointF(x.toFloat(), y.toFloat())) ?: return engine.visibleBounds() }
        return MapBounds(corners.maxOf { it.lat }, corners.minOf { it.lat }, corners.maxOf { it.lng }, corners.minOf { it.lng })
    }

    /** Where [bounds] lands on screen and the area a fit would frame it in, both in pixels; null before the map is up. */
    fun screenFraming(bounds: GeometryBounds): Pair<Rect, Rect>? {
        val engine = engine ?: return null
        val (width, height) = size ?: return null
        val corners = listOf(bounds.minLat to bounds.minLng, bounds.minLat to bounds.maxLng, bounds.maxLat to bounds.minLng, bounds.maxLat to bounds.maxLng)
            .map { (lat, lng) -> engine.screenPoint(Coordinates(lat, lng), behindGlobe = true) ?: return null }
        val left = corners.minOf { it.x }.toDouble()
        val top = corners.minOf { it.y }.toDouble()
        val box = Rect(left, top, corners.maxOf { it.x } - left, corners.maxOf { it.y } - top)
        val fit = fitPadding() ?: return null
        val view = Rect(fit.left, fit.top, (width - fit.left - fit.right).coerceAtLeast(1.0), (height - fit.top - fit.bottom).coerceAtLeast(1.0))
        return box to view
    }

    /**
     * The padding, in pixels, that frames a fit in the area above the sheet with the place view's margins
     * (`calculateFitPadding`), clear of the map's buttons. The buttons' inset applies to both sides so a fit stays
     * centred under the map's padding.
     */
    private fun fitPadding(): Padding? {
        val (width, height) = size ?: return null
        val dp = { px: Double -> px / density }
        val left = (leftPadding + controlsEnd).toDouble()
        val visibleWidth = (width - leftPadding - rightPadding - 2 * controlsEnd).coerceAtLeast(1.0)
        val fit = calculateFitPadding(Rect(dp(left), 0.0, dp(visibleWidth), dp(height - bottomPadding)), dp(width), dp(height))
        return Padding(fit.top * density, fit.right * density, fit.bottom * density, fit.left * density)
    }

    /** Fits [bounds] inside [fitPadding]. */
    fun fitVisible(bounds: GeometryBounds, maxZoom: Double, durationMs: Int, flat: Boolean = false, north: Boolean = false) {
        fitBounds(bounds, fitPadding() ?: return, maxZoom, durationMs, flat, north)
    }

    /** Frames search results above the sheet over the default second. */
    override fun fitBounds(bounds: GeometryBounds, maxZoom: Double) = fitVisible(bounds, maxZoom, DEFAULT_FIT_DURATION_MS)
    /** Called whenever the map comes to rest, with where it rests. */
    var onCameraIdle: ((MapCamera) -> Unit)? = null

    /** The bearing a user's rotation should settle on, given where it ended; null leaves it. */
    var rotationSnap: ((bearing: Double, center: Coordinates) -> Double?)? = null

    /** How Locate moves the camera to the user. */
    var locateSpeed: LocateFlySpeed = LocateFlySpeed.Normal

    private var snapPending = false

    /** Centres on [center] at [zoom] at once, keeping the bearing and pitch. */
    fun jumpTo(center: Coordinates, zoom: Double) {
        engine?.jump(center, zoom)
    }

    /** Flies to [center] at [zoom], keeping the bearing and pitch, centred above [bottomPadding]. */
    fun flyTo(center: Coordinates, zoom: Double) {
        engine?.fly(center, zoom)
    }

    /** Fits [bounds] inside [padding] (pixels, obstruction included), no closer than [maxZoom]; [flat] levels the pitch, [north] the bearing. */
    fun fitBounds(bounds: GeometryBounds, padding: Padding, maxZoom: Double, durationMs: Int, flat: Boolean = false, north: Boolean = false) {
        engine?.fit(bounds, padding, covered(), maxZoom, durationMs, flat, north)
    }

    /** Zooms by [levels] about the visible centre, as the zoom buttons and the map's accessibility actions do. */
    fun zoomBy(levels: Double) {
        engine?.zoom(levels)
    }

    /** Pans by a fraction of the visible map: [dx] east and [dy] south, each from -1 to 1. */
    fun panBy(dx: Float, dy: Float) {
        val (_, screen) = visibleCenter() ?: return
        val (width, height) = size ?: return
        val to = PointF(screen.x + dx * (width - startPadding).toFloat(), screen.y + dy * (height - bottomPadding).toFloat())
        engine?.pan(screen, to)
    }

    /** Turns the map by [degrees] clockwise, as Shift+arrows and Ctrl+drag do. */
    fun rotateBy(degrees: Double) {
        val engine = engine ?: return
        engine.orient((engine.camera ?: return).bearing + degrees)
    }

    /** Tilts the map by [degrees], within the engine's pitch limits, as Shift+arrows and Shift+drag do. */
    fun tiltBy(degrees: Double) {
        val engine = engine ?: return
        engine.tilt(((engine.camera ?: return).pitch + degrees).coerceIn(0.0, engine.maxPitch))
    }

    /** Faces north and lays the map flat, as the web's `resetNorth`. */
    fun resetNorth() {
        engine?.resetNorth()
    }

    internal fun rotationEnded() {
        snapPending = true
    }

    /** Runs once after a user's rotation settles (`snapRotation`), never after a programmatic move. */
    internal fun settled() {
        val engine = engine ?: return
        val camera = engine.camera ?: return
        onCameraIdle?.invoke(camera)
        if (!snapPending) return
        snapPending = false
        val bearing = rotationSnap?.invoke(camera.bearing, Coordinates(camera.lat, camera.lng)) ?: return
        engine.snapRotation(bearing)
    }

    /** Requires location permission to have been granted. Moves at [locateSpeed] (`locateMove`). */
    fun followUserLocation(context: Context) {
        engine?.locate(context)
    }

    /** Debug: animates the pitch 0 → 30 → 0 every 3 seconds, logging each frame's pitch under `PitchCycle`. */
    suspend fun cyclePitch() {
        val map = snapshotFlow { map }.filterNotNull().first()
        val logFrame = MapLibreMap.OnCameraMoveListener {
            Log.d("PitchCycle", "pitch=%.3f fov=%.3f".format(map.cameraPosition.tilt, map.fieldOfView))
        }
        map.addOnCameraMoveListener(logFrame)
        try {
            var pitch = 30.0
            while (true) {
                delay(3_000)
                Log.d("PitchCycle", "animate to $pitch")
                map.animateCamera(CameraUpdateFactory.tiltTo(pitch), 2_000)
                pitch = if (pitch == 0.0) 30.0 else 0.0
            }
        } finally {
            map.removeOnCameraMoveListener(logFrame)
        }
    }
}

/** Brings MapLibre back while this is shown and [drawing], for what a view draws on its style. */
@Composable
internal fun NeedsMapLibre(state: MapCanvasState, drawing: Boolean) {
    if (drawing) DisposableEffect(state) {
        state.mapLibreViews++
        onDispose { state.mapLibreViews-- }
    }
}

@Composable
fun rememberMapCanvasState(initialCamera: () -> MapCamera) = remember { MapCanvasState(initialCamera) }

/**
 * The map, drawn by the engine in use (`MapEngineStore`). The one before it stays until the next one draws, and hands it
 * the camera; everything else both draw from [state].
 */
@Composable
fun MapCanvas(
    state: MapCanvasState,
    style: MapCanvasStyle?,
    terrain3d: Boolean,
    objects3d: Boolean,
    buildings3d: Boolean,
    layerVisibility: Map<String, Boolean>,
    dayNight: DayNightState?,
    globeSky: GlobeSkySettings?,
    modifier: Modifier = Modifier,
    runtimeLayers: RuntimeLayers = RuntimeLayers(),
    seasons: Boolean = true,
    shadows: ShadowMode = ShadowMode.DEFAULT,
    now: () -> Long = System::currentTimeMillis,
    /** Logs the engine's GPU frame stats under `ParchmentFrames` once a second. */
    frameStats: Boolean = false,
    /** The satellite basemaps' sources, for an engine that takes them apart from the style. */
    imagery: List<ImagerySource> = emptyList(),
    /** The names that show, which MapLibre reads from [layerVisibility]. */
    labels: LabelSettings = LabelSettings(),
    /** Roads drawn in detail, which MapLibre reads from [style]. */
    hdRoads: Boolean = true,
    /** The look the settings ask for, for an engine that needs no loaded [style]. */
    variant: MapStyleVariant? = null,
) {
    val engines = LocalAppContainer.current.mapEngineStore
    val chosen by engines.engine.collectAsStateWithLifecycle()
    val wanted = if (state.needsMapLibre) MapEngineId.MapLibre else chosen
    var drawn by remember { mutableStateOf(wanted) }
    LaunchedEffect(wanted, state.loadedStyle != null) {
        if (wanted == MapEngineId.MapLibre && state.loadedStyle != null) drawn = MapEngineId.MapLibre
    }
    val guiding = state.guidance != null
    LaunchedEffect(guiding) { if (guiding) engines.guidanceStarted() }
    // Android gives a new map its surface only when the window draws, which it doesn't by itself under the settings.
    val window = LocalView.current
    val starting = wanted != drawn || (wanted == MapEngineId.Ressel && state.engine == null)
    LaunchedEffect(window, starting) {
        while (starting) {
            window.invalidate()
            delay(SURFACE_NUDGE_MS)
        }
    }

    state.isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    LaunchedEffect(state.engine, state.bottomPadding, state.startPadding) {
        val start = state.startPadding.toDouble()
        state.engine?.setPadding(Padding(0.0, if (state.isRtl) start else 0.0, state.bottomPadding.toDouble(), if (state.isRtl) 0.0 else start))
    }

    fun take(engine: MapEngine) {
        if (state.engine === engine) return
        state.currentCamera()?.let { engine.jump(it) }
        state.engine = engine
        drawn = MapEngineId.Ressel
    }

    Box(modifier) {
        if (wanted == MapEngineId.MapLibre || drawn == MapEngineId.MapLibre) {
            MapLibreCanvas(
                state, style, terrain3d, objects3d, buildings3d, layerVisibility, dayNight, globeSky,
                Modifier.fillMaxSize().zIndex(if (drawn == MapEngineId.MapLibre) 1f else 0f), runtimeLayers, seasons, shadows, now, frameStats,
            )
        }
        if (wanted == MapEngineId.Ressel || drawn == MapEngineId.Ressel) {
            resselEngine?.Canvas(
                state, MapScene(style, terrain3d, objects3d, buildings3d, shadows, imagery, dayNight, labels, hdRoads, variant),
                // With no map underneath, the engine takes touches before it has drawn anything.
                onReady = { engine -> if (drawn == MapEngineId.Ressel) take(engine) },
                onShown = { engine ->
                    take(engine)
                    LaunchSplash.mapAnswers()
                },
                onFailed = engines::resselFailed,
                Modifier.fillMaxSize(),
            )
            if (drawn == MapEngineId.Ressel) CornerAttribution(state)
        }
    }
}

/**
 * The map as MapLibre draws it. [layerVisibility] shows or hides style layers by id at runtime, without a style reload, after
 * every load; [dayNight] is the day/night overlay's state while the style draws one. [globeSky] is the sky around
 * the globe, null on a flat map. [seasons] turns the 3D objects' plants with the year. [runtimeLayers] are added
 * after every load and changed in place, without a style reload.
 */
@Composable
private fun MapLibreCanvas(
    state: MapCanvasState,
    style: MapCanvasStyle?,
    terrain3d: Boolean,
    objects3d: Boolean,
    buildings3d: Boolean,
    layerVisibility: Map<String, Boolean>,
    dayNight: DayNightState?,
    globeSky: GlobeSkySettings?,
    modifier: Modifier,
    runtimeLayers: RuntimeLayers,
    seasons: Boolean,
    shadows: ShadowMode,
    now: () -> Long,
    frameStats: Boolean,
) {
    val context = LocalContext.current
    val container = LocalAppContainer.current
    val currentVisibility by rememberUpdatedState(layerVisibility)
    val currentBuildings3d by rememberUpdatedState(buildings3d)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val powerSave by LocalAppContainer.current.powerStore.saving.collectAsStateWithLifecycle()
    val thermal = rememberThermalTier()
    val lowEnd = remember { context.isLowEndDevice() }
    val mapView = remember {
        MapLibreStart.ensure(context)
        // `--es antialias <samples>` overrides the tier in debug builds, for side-by-side captures.
        val asked = if (BuildConfig.DEBUG) (context as? Activity)?.intent?.getStringExtra("antialias")?.toIntOrNull() else null
        val samples = asked ?: mapRenderQuality(powerSave, lowEnd, thermal).antialiasingSamples
        val options = MapLibreMapOptions.createFromAttributes(context).antialiasingSampleCount(samples)
        // Beside a second engine's surface, this one's stays above it, so the switch shows only once that one draws.
        if (resselEngine != null) options.renderSurfaceOnTop(true)
        MapInputView(context, options).apply { onCreate(null) }
    }
    val settler = remember { Handler(Looper.getMainLooper()) }
    val frameCap = remember(mapView) { FrameCap(mapView, lowEnd) }
    val carConnected by LocalAppContainer.current.carConnected.collectAsStateWithLifecycle()
    val mapSettings by LocalAppContainer.current.mapStore.settings.collectAsStateWithLifecycle()
    SideEffect { mapView.pointerGestures = mapSettings.pointerGesture }
    LaunchedEffect(state.map, state.guidance != null, powerSave, thermal, terrain3d, carConnected) {
        val map = state.map ?: return@LaunchedEffect
        frameCap.carConnected = carConnected
        frameCap.guiding = state.guidance != null
        frameCap.powerSave = powerSave
        frameCap.thermal = thermal
        frameCap.heavy3d = terrain3d
        frameCap.apply()
        frameCap.applyQuality(map)
    }
    DisposableEffect(mapView) {
        val listener = MapView.OnDidFinishRenderingFrameWithStatsListener { fully, _ ->
            LaunchTiming.mark("first map frame")
            if (state.isStyleLoaded) {
                LaunchTiming.mark("first styled frame")
                LaunchSplash.mapDrew(fully)
            }
            if (fully) LaunchTiming.mark("map fully rendered")
        }
        mapView.addOnDidFinishRenderingFrameListener(listener)
        onDispose { mapView.removeOnDidFinishRenderingFrameListener(listener) }
    }
    if (frameStats) DisposableEffect(mapView) {
        val window = FrameStatsWindow()
        val listener = MapView.OnDidFinishRenderingFrameWithStatsListener { _, stats ->
            window.add(
                nowMs = SystemClock.elapsedRealtime(),
                gpuFrameMs = stats.gpuFrameMs,
                gpuPassMs = stats.gpuPassMs,
                vertexArraysCreatedTotal = stats.numVertexArraysCreated,
                cpuFrameMs = (stats.encodingTime + stats.renderingTime) * 1000.0,
                drawCalls = stats.numDrawCalls,
                nowNs = SystemClock.elapsedRealtimeNanos(),
            )?.let { Log.i("ParchmentFrames", it) }
        }
        val sources = SourceUpdateWindow()
        val sourceListener = MapView.OnSourceChangedListener { id ->
            sources.add(SystemClock.elapsedRealtime(), id)?.let { Log.i("ParchmentFrames", it) }
        }
        mapView.addOnDidFinishRenderingFrameListener(listener)
        mapView.addOnSourceChangedListener(sourceListener)
        onDispose {
            mapView.removeOnDidFinishRenderingFrameListener(listener)
            mapView.removeOnSourceChangedListener(sourceListener)
        }
    }
    val activityIntent = (context as? Activity)?.intent
    val recordName = activityIntent?.getStringExtra("record-camera")
    if (recordName != null) DisposableEffect(state.map, recordName) {
        val map = state.map ?: return@DisposableEffect onDispose {}
        val stop = startCameraRecording(map, File(context.getExternalFilesDir(null), recordName))
        onDispose { stop() }
    }
    val replayName = activityIntent?.getStringExtra("replay-camera")
    LaunchedEffect(state.map, replayName) {
        val map = state.map ?: return@LaunchedEffect
        val name = replayName ?: return@LaunchedEffect
        frameCap.replaying = true
        frameCap.apply()
        try {
            replayCameraTrace(map, File(context.getExternalFilesDir(null), name))
        } finally {
            frameCap.replaying = false
            frameCap.apply()
        }
    }

    DisposableEffect(lifecycle, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            settler.removeCallbacksAndMessages(null)
            state.map = null
            // The next engine may have taken over already.
            if (state.engine is MapLibreEngine) state.engine = null
            state.look = null
            state.planView = null
            state.loadedStyle = null
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            map.setMaxPitchPreference(MapCamera.MAX_PITCH)
            val initial = state.currentCamera() ?: state.initialCamera()
            map.cameraPosition = initial.toCameraPosition()
            // CameraPosition.Builder clamps tilt to 60°; a tilt update takes the map's own maximum.
            map.moveCamera(CameraUpdateFactory.tiltTo(initial.pitch))
            state.bearing = map.cameraPosition.bearing.toFloat()
            state.pitch = map.cameraPosition.tilt.toFloat()
            map.uiSettings.apply {
                isCompassEnabled = false
                isLogoEnabled = false
            }
            val planView = PlanViewProjection(map, mapView)
            planView.update()
            map.addOnCameraMoveListener {
                val camera = map.cameraPosition
                state.bearing = camera.bearing.toFloat()
                state.pitch = camera.tilt.toFloat()
                state.cameraMoves++
                planView.update(camera)
            }
            fun rest() {
                state.isMoving = false
                frameCap.moving = false
                frameCap.gesture = false
                frameCap.apply()
                state.cameraMoves++
                state.lastMoveByUser = state.gestureSinceIdle
                state.gestureSinceIdle = false
                state.cameraIdles++
                state.settled()
            }
            val settle = object : Runnable {
                override fun run() {
                    val wait = state.guidedMove.restsIn(SystemClock.uptimeMillis())
                    if (wait > 0) settler.postDelayed(this, wait) else rest()
                }
            }
            map.addOnCameraMoveStartedListener { reason ->
                val guided = state.guidedMove.restsIn(SystemClock.uptimeMillis()) > 0
                if (!guided || reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) settler.removeCallbacks(settle)
                state.isMoving = true
                frameCap.moving = true
                frameCap.gesture = frameCap.gesture || reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE
                frameCap.apply()
                // A gesture's fling starts again as an animation, so a gesture anywhere in the move counts.
                if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) {
                    state.gestureSinceIdle = true
                    state.onUserGesture?.invoke()
                }
            }
            map.addOnMapClickListener { latLng ->
                if (state.onDismissTap?.invoke() == true) return@addOnMapClickListener true
                val screen = map.projection.toScreenLocation(latLng)
                state.onToolTap?.let { onTap ->
                    onTap(Coordinates(latLng.latitude, latLng.longitude), screen)
                    return@addOnMapClickListener true
                }
                if (state.onCanvasTap?.invoke(Coordinates(latLng.latitude, latLng.longitude), screen) == true) return@addOnMapClickListener true
                val density = mapView.resources.displayMetrics.density
                if (state.photoDotsOnly) return@addOnMapClickListener state.onPhotoDotTap?.invoke(screen) ?: true
                state.onMapTap?.let { onTap ->
                    val tap = map.poiAt(screen, density, state.clickableLayers)
                    onTap(tap?.first, tap?.second ?: Coordinates(latLng.latitude, latLng.longitude))
                    return@addOnMapClickListener true
                }
                map.liveMarkAt(screen, density)?.let { (family, id) ->
                    state.liveMarkTaps[family]?.let { onTap ->
                        onTap(id)
                        return@addOnMapClickListener true
                    }
                }
                if (state.onPriorityTap?.invoke(screen) == true) return@addOnMapClickListener true
                state.onUserDotTap?.let { onTap ->
                    if (state.userDotAt(screen, density)) {
                        onTap()
                        return@addOnMapClickListener true
                    }
                }
                map.searchResultAt(screen, density)?.let { id ->
                    state.onSearchResultTap?.invoke(id)
                    return@addOnMapClickListener true
                }
                map.savedPlaceAt(screen, density)?.let { state.savedPlaceLookup[it] }?.let { place ->
                    state.onSavedPlaceTap?.invoke(place)
                    return@addOnMapClickListener true
                }
                state.transitVehicles?.onTap?.let { onTap ->
                    map.transitVehicleAt(screen, density)?.let { id ->
                        onTap(id)
                        return@addOnMapClickListener true
                    }
                }
                map.recentPlaceAt(screen, density)?.let { id ->
                    state.onRecentPlaceTap?.invoke(id)
                    return@addOnMapClickListener true
                }
                val tap = map.poiAt(screen, density, state.clickableLayers)
                tap?.let { (poi, point) -> state.onPoiTap?.invoke(poi, point ?: Coordinates(latLng.latitude, latLng.longitude)) }
                tap != null || state.onPhotoDotTap?.invoke(screen) == true
            }
            // Registered before the stop drag's listener, so a press on a stop is left to it.
            map.addOnMapLongClickListener { latLng ->
                val pressed = map.projection.toScreenLocation(latLng)
                if (!mapView.inDoubleTap && state.onCanvasLongPress?.invoke(Coordinates(latLng.latitude, latLng.longitude), pressed) == true) return@addOnMapLongClickListener true
                val onPress = state.onContextMenu ?: return@addOnMapLongClickListener false
                val screen = pressed
                if (mapView.inDoubleTap) return@addOnMapLongClickListener false
                if (state.onStopDragged != null && map.stopAt(screen, mapView.resources.displayMetrics.density) != null) return@addOnMapLongClickListener false
                if (!mapView.startedByMouse) mapView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                onPress(Coordinates(latLng.latitude, latLng.longitude), screen, mapView.startedByMouse)
                true
            }
            mapView.onGestureStart = { byMouse ->
                state.placement = placementModeFor(byMouse)
                state.onGestureStart?.invoke(byMouse)
            }
            mapView.touchObserver = { event -> state.touchObserver?.invoke(event) }
            mapView.onPointerDrag = { motion, dx, dy ->
                val camera = map.cameraPosition
                val turned = dragOrientation(motion, MapOrientation(camera.bearing, camera.tilt), dx, dy)
                map.moveCamera(CameraUpdateFactory.newCameraPosition(
                    CameraPosition.Builder(camera).bearing(turned.bearing).tilt(turned.tilt.coerceIn(0.0, map.maxPitch)).build(),
                ))
            }
            mapView.onPointerDragEnd = {
                state.rotationEnded()
                settler.post(settle)
            }
            fun pointerGesture() {
                state.gestureSinceIdle = true
                state.onUserGesture?.invoke()
            }
            mapView.onPointerZoom = { levels, x, y ->
                val held = map.projection.fromScreenLocation(PointF(x, y))
                // zoomBy(_, Point) re-centres on the point rather than holding it, so the map is shifted back after.
                map.moveCamera(CameraUpdateFactory.zoomBy(levels))
                // Off the globe there's no point to hold, so the zoom stays about the centre.
                if (held.latitude.isFinite() && abs(held.latitude) < 85) {
                    val moved = map.projection.toScreenLocation(held)
                    if (moved.x.isFinite() && moved.y.isFinite()) map.scrollBy(x - moved.x, y - moved.y)
                }
                pointerGesture()
            }
            mapView.onPointerPan = { dx, dy ->
                map.scrollBy(dx, dy)
                pointerGesture()
            }
            mapView.onSecondaryClick = { x, y ->
                val latLng = map.projection.fromScreenLocation(PointF(x, y))
                state.onContextMenu?.invoke(Coordinates(latLng.latitude, latLng.longitude), PointF(x, y), true)
            }
            map.addOnRotateListener(object : MapLibreMap.OnRotateListener {
                override fun onRotateBegin(detector: RotateGestureDetector) = Unit
                override fun onRotate(detector: RotateGestureDetector) = Unit
                override fun onRotateEnd(detector: RotateGestureDetector) = state.rotationEnded()
            })
            map.addOnCameraIdleListener {
                settler.removeCallbacks(settle)
                val wait = state.guidedMove.restsIn(SystemClock.uptimeMillis())
                if (wait > 0) settler.postDelayed(settle, wait) else rest()
            }
            state.density = mapView.resources.displayMetrics.density
            state.size = mapView.width.toDouble() to mapView.height.toDouble()
            mapView.addOnLayoutChangeListener { _, left, top, right, bottom, _, oldTop, _, oldBottom ->
                state.size = (right - left).toDouble() to (bottom - top).toDouble()
                if (bottom - top != oldBottom - oldTop) planView.update()
            }
            state.planView = planView
            state.look = MapLook(map, container.mapEngineAssets, container.shadeTuner)
            state.map = map
            state.engine = MapLibreEngine(map, state)
        }
    }

    LaunchedEffect(state.map, style) {
        val map = state.map ?: return@LaunchedEffect
        val look = state.look ?: return@LaunchedEffect
        if (style == null) return@LaunchedEffect
        state.loadedStyle = null
        state.clickableLayers = style.clickableLayers
        look.prepare(style)
        map.setStyle(Style.Builder().fromJson(style.json)) { loaded ->
            state.buildings3d = currentBuildings3d
            look.styleLoaded(loaded, style, currentVisibility, currentBuildings3d)
            state.planView?.styleLoaded(style.globe)
            state.loadedStyle = LoadedStyle(loaded, style)
            LaunchTiming.mark("style loaded")
        }
    }

    LaunchedEffect(state.loadedStyle, terrain3d, objects3d) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        state.look?.setTerrain(loaded, terrain3d, objects3d)
    }

    val assets = container.mapEngineAssets
    val reducedMotion = rememberReduceMotion()
    LaunchedEffect(state.loadedStyle, objects3d, seasons, reducedMotion) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        state.look?.setObjects(loaded, objects3d, seasons, reducedMotion)
    }

    val wantsGlobeSky = globeSky != null
    LaunchedEffect(state.map, wantsGlobeSky) {
        val map = state.map ?: return@LaunchedEffect
        if (wantsGlobeSky) assets.handGlobeSkyImages(map)
    }

    LaunchedEffect(state.loadedStyle, globeSky) {
        val map = state.map ?: return@LaunchedEffect
        if (state.loadedStyle == null) return@LaunchedEffect
        map.setGlobeSky(globeSky?.let { GlobeSkyOptions(it.satellite, it.hidden, it.lighting, false, it.timeMillis) })
    }

    val added = remember { object { var layers: AddedLayers? = null } }
    LaunchedEffect(state.loadedStyle, runtimeLayers) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val layers = added.layers?.takeIf { it.style === loaded.style } ?: AddedLayers(loaded.style).also { added.layers = it }
        layers.sync(runtimeLayers) { currentVisibility[it] ?: false }
    }

    LaunchedEffect(state.loadedStyle, layerVisibility) {
        state.loadedStyle?.style?.applyLayerVisibility(layerVisibility)
    }

    LaunchedEffect(state.loadedStyle, buildings3d) {
        state.buildings3d = buildings3d
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        state.look?.setBuildings3d(loaded.style, loaded.source.controls.buildings3d, buildings3d)
    }

    DayNightEffect(state, dayNight)
    SearchResultsEffect(state)
    TripLayerEffect(state, mapView)
    RouteLineEffect(state)
    RouteBuilderLineEffect(state)
    LayerPreviewEffect(state)
    RouteInsightsEffect(state)
    TimelineLayerEffect(state)
    GuidanceRouteEffect(state, mapView)
    UserLocationDotEffect(state)
    GuidanceDeckEffect(state, mapView)
    TransitLineEffect(state)
    TransitVehiclesEffect(state)
    CanvasLayersEffect(state, CanvasRenderKey.MAP)
    CanvasLayersEffect(state, CanvasRenderKey.EDITOR)
    CanvasLayersEffect(state, CanvasRenderKey.PUBLIC)
    SavedPlacesEffect(state)
    CollectionMarkersEffect(state)
    RecentPlacesEffect(state)
    BuildingShadeEffect(state, buildings3d, shadows, now)
    ContextMenuPinEffect(state)
    PegmanEffect(state, mapView)

    val accent = MaterialTheme.colorScheme.primary
    LaunchedEffect(state.loadedStyle, state.selection, accent) {
        state.loadedStyle?.style?.showSelection(state.selection, accent)
    }

    // MapLibre's own "i" is a fixed bitmap; the app draws its attribution as a map control instead.
    LaunchedEffect(state.map) { state.map?.uiSettings?.isAttributionEnabled = false }

    var meshCredits by remember { mutableStateOf(emptyList<String>()) }
    DisposableEffect(mapView, state.map) {
        val map = state.map
        val listener = MapView.OnMeshCreditsChangedListener { meshCredits = map?.meshCredits?.toList().orEmpty() }
        mapView.addOnMeshCreditsChangedListener(listener)
        onDispose { mapView.removeOnMeshCreditsChangedListener(listener) }
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize().then(rememberMapSemantics(state)))
        if (state.map != null) CornerAttribution(state, googleMark = meshCredits.isNotEmpty())
    }
}

/** The attribution button in the map's bottom start corner, clear of what the app covers. */
@Composable
private fun BoxScope.CornerAttribution(state: MapCanvasState, googleMark: Boolean = false) {
    val engine = state.engine ?: return
    val wide = LocalLayoutMode.current.floating
    val density = LocalDensity.current
    // Beside the wide layout's card, else just above the sheet's peek; the 48 dp target overhangs the 32 dp disc.
    val card = if (wide) rememberFloatingCard().end + ATTRIBUTION_MARGIN else ATTRIBUTION_MARGIN
    val start = maxOf(card, with(density) { maxOf(state.guidanceStartPadding, state.shellStartPadding).toDp() } + ATTRIBUTION_MARGIN)
    val bottom = if (wide) ATTRIBUTION_MARGIN else ATTRIBUTION_MARGIN + with(density) { state.bottomInset.toDp() }
    AttributionControl(engine, Modifier.align(Alignment.BottomStart).padding(start = start, bottom = bottom), googleMark)
}

/** The attribution's offset from the map's corner, less the touch target's overhang so the disc sits 12 dp in. */
private val ATTRIBUTION_MARGIN = 4.dp

/** The plan view's camera: a near-orthographic field of view and tight clip planes when flat on a flat map, the default otherwise. */
internal class PlanViewProjection(private val map: MapLibreMap, private val view: MapView) {
    private val defaultFov = map.fieldOfView
    private var globe = false
    private var lastRoofEdgeOpacity = -1.0
    private var roofEdgeStyle: Style? = null
    private var roofEdge: LineLayer? = null
    private var lastPlanes: ClipPlanes? = null
    private var planesSet = false
    private var updating = false
    private var stale = false

    fun update(camera: CameraPosition = map.cameraPosition) {
        // Setting the field of view can end a camera animation, whose move event calls back in here.
        if (updating) {
            stale = true
            return
        }
        updating = true
        try {
            applyCamera(camera)
            while (stale) {
                stale = false
                applyCamera(map.cameraPosition)
            }
        } finally {
            updating = false
        }
    }

    private fun applyCamera(camera: CameraPosition) {
        val topDown = isTopDown(camera.tilt, globeRendersAt(globe, camera.zoom))
        updateRoofEdge(camera.tilt)
        val wanted = if (topDown) ORTHO_FOV else defaultFov
        val fov = map.fieldOfView
        if (abs(fov - wanted) >= 0.001) map.fieldOfView = wanted
        // After the field of view: the planes scale with the camera distance it sets.
        val planes = if (topDown && view.height > 0) planClipPlanes(map.fieldOfView, viewHeightDp()) else null
        if (planesSet && planes == lastPlanes) return
        planesSet = true
        lastPlanes = planes
        map.setNearFarZ(planes?.let { NearFarZ(it.nearZ, it.farZ) })
    }

    fun styleLoaded(globe: Boolean) {
        this.globe = globe
        lastRoofEdgeOpacity = -1.0
        planesSet = false
        update()
    }

    private fun updateRoofEdge(tilt: Double) {
        val style = map.style
        if (style !== roofEdgeStyle) {
            roofEdgeStyle = style
            roofEdge = style?.getLayerAs(BUILDING_ROOF_EDGE_LAYER)
        }
        val layer = roofEdge ?: return
        val opacity = roofEdgeOpacity(tilt)
        if (opacity == lastRoofEdgeOpacity) return
        lastRoofEdgeOpacity = opacity
        layer.setProperties(PropertyFactory.lineOpacity(opacity.toFloat()))
    }

    private fun viewHeightDp() = view.height / view.resources.displayMetrics.density.toDouble()
}

/** Applies [mapFrameCap] and [mapRenderQuality] to the view, only when they change. */
private class FrameCap(private val view: MapView, private val lowEnd: Boolean) {
    var moving = false
    var gesture = false
    var replaying = false
    var guiding = false
    var powerSave = false
    var thermal = ThermalTier.Nominal
    var heavy3d = false
    var carConnected = false
    private var applied: Int? = null

    fun apply() {
        val fps = mapFrameCap(
            moving = moving || replaying,
            gesture = gesture || replaying,
            guiding = guiding,
            powerSave = powerSave,
            thermal = thermal,
            lowEnd = lowEnd,
            heavy3d = heavy3d,
            carConnected = carConnected,
        )
        if (fps == applied) return
        applied = fps
        view.setMaximumFps(fps)
    }

    private var appliedQuality: RenderQuality? = null
    private var appliedPlacementMs: Long? = null

    fun applyQuality(map: MapLibreMap) {
        val phone = mapRenderQuality(powerSave, lowEnd, thermal)
        val quality = if (carConnected) phone.lowered() else phone
        if (quality != appliedQuality) {
            appliedQuality = quality
            map.applyRenderQuality(quality)
        }
        val placementMs = mapPlacementIntervalMs(quality, thermal)
        if (placementMs != appliedPlacementMs) {
            appliedPlacementMs = placementMs
            map.setPlacementInterval(placementMs)
        }
    }
}

private const val THERMAL_HEADROOM_POLL_MS = 11_000L
private const val THERMAL_HEADROOM_FORECAST_SECS = 10

@Composable
private fun rememberThermalTier(): ThermalTier {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(PowerManager::class.java) }
    var status by remember(power) { mutableIntStateOf(power.currentThermalStatus) }
    var headroom by remember(power) { mutableFloatStateOf(Float.NaN) }
    var tier by remember(power) { mutableStateOf(thermalTierOf(status)) }

    fun recompute() {
        tier = thermalTierOf(status, headroom, tier)
    }

    DisposableEffect(context, power) {
        val listener = PowerManager.OnThermalStatusChangedListener { next ->
            status = next
            recompute()
        }
        power.addThermalStatusListener(context.mainExecutor, listener)
        onDispose { power.removeThermalStatusListener(listener) }
    }

    LaunchedEffect(power) {
        while (true) {
            val next = runCatching { power.getThermalHeadroom(THERMAL_HEADROOM_FORECAST_SECS) }.getOrDefault(Float.NaN)
            if (!next.isNaN()) {
                headroom = next
                recompute()
            }
            delay(THERMAL_HEADROOM_POLL_MS)
        }
    }
    return tier
}

/** The engine's render quality and the terrain's load mode for [quality]. */
internal fun MapLibreMap.applyRenderQuality(quality: RenderQuality) {
    setRenderQuality(
        when (quality) {
            RenderQuality.High -> MapLibreMap.RENDER_QUALITY_HIGH
            RenderQuality.Balanced -> MapLibreMap.RENDER_QUALITY_BALANCED
            RenderQuality.Battery -> MapLibreMap.RENDER_QUALITY_BATTERY
        },
    )
    setTerrainLoadMode(if (quality == RenderQuality.Battery) TerrainLoadMode.PERFORMANCE else TerrainLoadMode.BALANCED)
}

internal fun Context.isLowEndDevice(): Boolean {
    val activity = getSystemService(ActivityManager::class.java)
    val memory = ActivityManager.MemoryInfo().also(activity::getMemoryInfo)
    val performanceClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
    return isLowEndDevice(activity.isLowRamDevice, memory.totalMem, performanceClass)
}

private fun MapCamera.toCameraPosition() = CameraPosition.Builder()
    .target(LatLng(lat, lng))
    .zoom(zoom)
    .bearing(bearing)
    .build()
