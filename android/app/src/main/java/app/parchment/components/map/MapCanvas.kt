package app.parchment.components.map

import app.parchment.components.shell.LaunchSplash
import app.parchment.components.shell.LaunchTiming
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import app.parchment.components.map.controls.AttributionControl
import androidx.compose.ui.platform.LocalConfiguration
import app.parchment.lib.layout.floatingSheetWidth
import app.parchment.components.sheet.FLOATING_MARGIN
import app.parchment.components.sheet.rememberFloatingCard
import androidx.compose.ui.platform.LocalDensity
import app.parchment.components.shell.LocalLayoutMode
import app.parchment.components.map.markers.LiveFamily
import app.parchment.components.map.markers.UserLocationDotEffect
import app.parchment.components.map.markers.liveMarkAt
import app.parchment.lib.directions.RouteProfileType
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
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
import java.io.File
import app.parchment.lib.map.RenderQuality
import app.parchment.lib.map.ThermalTier
import app.parchment.lib.map.isLowEndDevice
import app.parchment.lib.map.mapPlacementIntervalMs
import app.parchment.lib.map.mapRenderQuality
import app.parchment.lib.map.lowered
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.lib.map.thermalTierOf
import android.view.HapticFeedbackConstants
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import app.parchment.components.map.accessibility.rememberMapSemantics
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.parchment.lib.map.DeckPlan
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
import kotlin.math.roundToInt
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.MapOrientation
import app.parchment.lib.map.dragOrientation
import app.parchment.lib.map.mapFrameCap
import app.parchment.lib.map.TunnelPlan
import app.parchment.lib.map.deckPlan
import app.parchment.lib.map.tunnelPlan
import app.parchment.lib.map.TerrainMap
import app.parchment.lib.map.setMap3dTerrain
import app.parchment.lib.map.camera.BUILDING_ROOF_EDGE_LAYER
import app.parchment.lib.map.camera.ORTHO_FOV
import app.parchment.lib.map.camera.globeRendersAt
import app.parchment.lib.map.camera.isTopDown
import app.parchment.lib.map.camera.LOCATE_ZOOM
import app.parchment.lib.map.camera.LocateFlySpeed
import app.parchment.lib.map.camera.LocateMove
import app.parchment.lib.map.camera.flyToDurationMs
import app.parchment.lib.map.camera.locateMove
import org.maplibre.android.gestures.RotateGestureDetector
import app.parchment.lib.map.camera.planClipPlanes
import app.parchment.lib.map.camera.roofEdgeOpacity
import app.parchment.LocalAppContainer
import app.parchment.lib.mapglobe.GlobeSkySettings
import app.parchment.components.ui.rememberPowerSaveMode
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.mapobjects.LandmarkSettings
import app.parchment.lib.mapobjects.landmarkSettings
import app.parchment.lib.mapobjects.objectSettings
import app.parchment.lib.mapobjects.objectsShown
import app.parchment.lib.mapstyle.Buildings3dControls
import app.parchment.lib.mapstyle.MapControls
import app.parchment.lib.mapstyle.TerrainSource
import app.parchment.lib.mapstyle.TerrainSpec
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.location.LocationComponentActivationOptions
import org.maplibre.android.location.OnCameraTrackingChangedListener
import org.maplibre.android.location.modes.CameraMode
import org.maplibre.android.maps.DeckOptions
import org.maplibre.android.maps.GlobeSkyOptions
import org.maplibre.android.maps.LandmarkOptions
import org.maplibre.android.maps.ObjectOptions
import org.maplibre.android.maps.VehiclePuck
import app.parchment.lib.guidance.DeckProfile
import app.parchment.lib.guidance.RouteSpan
import app.parchment.lib.guidance.liftAt
import java.time.LocalDate
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.NearFarZ
import org.maplibre.android.maps.Style
import org.maplibre.android.maps.TerrainLoadMode
import org.maplibre.android.maps.TunnelOptions
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.FillLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.RasterDemSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.android.style.terrain.Terrain
import kotlin.math.abs
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

private const val LOCATE_ZOOM = 15.0
private const val USER_DOT_HIT_DP = 30f
private const val TILT_EPSILON_DEG = 0.5f
private const val DEFAULT_FIT_DURATION_MS = 1_000
private const val SNAP_EASE_MS = 300
private const val BUILDING_2D_LAYER = "Building"
private const val BUILDING_2D_FLAT_JSON =
    """{"paint":{"fill-opacity":["interpolate",["linear"],["zoom"],13,0,13.5,["case",["any",["boolean",["feature-state","replaced"],false],["boolean",["feature-state","inside"],false]],0,0.3]]}}"""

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
private const val ZOOM_STEP_MS = 300

@Stable
class MapCanvasState(internal val initialCamera: () -> MapCamera) : SearchMap {
    internal var map: MapLibreMap? by mutableStateOf(null)
    internal var planView: PlanViewProjection? = null
    internal var loadedStyle: LoadedStyle? by mutableStateOf(null)
    internal var clickableLayers: List<String> = emptyList()

    var bearing by mutableFloatStateOf(0f)
        internal set

    val isStyleLoaded: Boolean get() = loadedStyle != null

    var pitch by mutableFloatStateOf(0f)
        internal set

    /** Turned off north or tilted off flat, past the web's `TILT_EPSILON_DEG`. */
    val isRotatedOrPitched: Boolean get() = abs(bearing) > TILT_EPSILON_DEG || abs(pitch) > TILT_EPSILON_DEG

    var isFollowingUser by mutableStateOf(false)
        internal set

    /** Whether the location component is drawing the traveller, so the dot's look can be applied. */
    var locationShown by mutableStateOf(false)
        private set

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
    val framingReady: Boolean get() = map != null && contentSheetAtRest && (bottomPadding > 0 || startPadding > 0)

    /** The start padding as a left edge, in pixels. */
    private val leftPadding: Int get() = if (isRtl) 0 else maxOf(startPadding, guidanceStartPadding)

    /** The start padding as a right edge, in pixels. */
    private val rightPadding: Int get() = if (isRtl) maxOf(startPadding, guidanceStartPadding) else 0

    internal var isRtl = false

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

    internal var density = 1f

    /** Re-frames the open place, as opening it did. */
    var returnToSelection: (() -> Unit)? by mutableStateOf(null)

    /** Where [point] is on the map view, in pixels; null while it's behind the globe. */
    fun screenLocation(point: Coordinates): Pair<Float, Float>? {
        val map = map ?: return null
        val latLng = LatLng(point.lat, point.lng)
        if (map.projection.isLocationOccluded(latLng)) return null
        val screen = map.projection.toScreenLocation(latLng)
        return screen.x to screen.y
    }

    /** Metres one screen point spans at [lat], or null before the map is up. */
    fun metersPerPixel(lat: Double): Double? = map?.projection?.getMetersPerPixelAtLatitude(lat)

    /** Where [x], [y] on the map view falls, or null before the map is up. */
    fun coordinatesAt(x: Float, y: Float): Coordinates? =
        map?.projection?.fromScreenLocation(PointF(x, y))?.let { Coordinates(it.latitude, it.longitude) }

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

    private var vehiclePuck: VehiclePuck? = null

    /** Draws the guidance vehicle at a pose ([model] a `VehiclePuck.MODEL_*`), or clears it with null. */
    fun showVehiclePuck(model: Int?, color: Int, lat: Double, lng: Double, bearing: Double, lift: Double = 0.0) {
        val map = map ?: return
        if (model == null) {
            if (vehiclePuck != null) map.setVehiclePuck(null)
            vehiclePuck = null
            return
        }
        val puck = vehiclePuck?.let { if (it.model != model || it.color != color) it.withModel(model, color) else it } ?: VehiclePuck(model, color, lat, lng, bearing)
        vehiclePuck = puck
        map.setVehiclePuck(puck.withPose(lat, lng, bearing).withLift(lift))
    }

    /** Called when a pan, pinch or rotate starts, which frees the guidance camera. */
    var onUserGesture: (() -> Unit)? = null

    internal val guidedMove = GuidedMove()

    /** Places the camera at once, the puck at [focalY] pixels from the top of the map view (`frameCamera`'s focal point). */
    fun placeGuidanceCamera(center: Coordinates, zoom: Double, pitch: Double, bearing: Double, focalY: Double) {
        val position = focalPosition(center, zoom, pitch, bearing, focalY) ?: return
        guidedMove.jumped(SystemClock.uptimeMillis())
        map?.moveCamera(CameraUpdateFactory.newCameraPosition(position))
    }

    /** As [placeGuidanceCamera], eased over [durationMs]. */
    fun easeGuidanceCamera(center: Coordinates, zoom: Double, pitch: Double, bearing: Double, focalY: Double, durationMs: Int) {
        val position = focalPosition(center, zoom, pitch, bearing, focalY) ?: return
        map?.easeCamera(CameraUpdateFactory.newCameraPosition(position), durationMs)
    }

    private fun focalPosition(center: Coordinates, zoom: Double, pitch: Double, bearing: Double, focalY: Double): CameraPosition? {
        val height = size?.second ?: return null
        val top = maxOf(0.0, 2 * focalY - height)
        val bottom = maxOf(0.0, height - 2 * focalY)
        return CameraPosition.Builder().target(LatLng(center.lat, center.lng)).zoom(zoom).tilt(pitch).bearing(bearing)
            .padding(leftPadding.toDouble(), top, rightPadding.toDouble(), bottom).build()
    }

    /** Flies to [center] with the given framing over [durationMs]. */
    fun flyGuidanceCamera(center: Coordinates, zoom: Double, pitch: Double, bearing: Double, durationMs: Int) {
        val map = map ?: return
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder().target(LatLng(center.lat, center.lng)).zoom(zoom).tilt(pitch).bearing(bearing).padding(leftPadding.toDouble(), 0.0, rightPadding.toDouble(), bottomPadding.toDouble()).build(),
            ),
            durationMs,
        )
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
        val map = map ?: return null
        val (width, height) = size ?: return null
        val screen = PointF((leftPadding + (width - leftPadding - rightPadding) / 2).toFloat(), ((height - bottomPadding) / 2).toFloat())
        val latLng = map.projection.fromScreenLocation(screen)
        return Coordinates(latLng.latitude, latLng.longitude) to screen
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
    fun currentCamera(): MapCamera? = map?.cameraPosition?.let { c -> c.target?.let { MapCamera(it.latitude, it.longitude, c.zoom, c.bearing, c.tilt) } }

    /** Flies to [camera] (`flyTo` with every field). */
    fun flyTo(camera: MapCamera) {
        map?.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder().target(LatLng(camera.lat, camera.lng)).zoom(camera.zoom).bearing(camera.bearing).tilt(camera.pitch).build()))
    }

    /** The zoom now, or null before the map is up. */
    val zoom: Double? get() = map?.cameraPosition?.zoom

    /** Turns the map's own one-finger pan and its double-tap zoom on or off, for drawing. */
    fun setGestures(scroll: Boolean, doubleTap: Boolean) {
        map?.uiSettings?.apply {
            isScrollGesturesEnabled = scroll
            isDoubleTapGesturesEnabled = doubleTap
            isQuickZoomGesturesEnabled = doubleTap
        }
    }

    /** What the saved-place layers drew, by feature id. */
    internal var savedPlaceLookup: Map<String, Bookmark> = emptyMap()

    /** The map's centre, above any sheet. */
    override fun center(): Coordinates? = map?.cameraPosition?.target?.let { Coordinates(it.latitude, it.longitude) }

    /** The box around the area the sheet leaves visible; the whole map when that isn't known. */
    override fun visibleBounds(): MapBounds? {
        val map = map ?: return null
        val (width, height) = size ?: return map.projection.visibleRegion.latLngBounds.toMapBounds()
        val bottom = (height - bottomPadding).coerceAtLeast(1.0)
        val left = leftPadding.toDouble()
        val right = (width - rightPadding).coerceAtLeast(left + 1)
        val corners = listOf(left to 0.0, right to 0.0, left to bottom, right to bottom)
            .map { (x, y) -> map.projection.fromScreenLocation(PointF(x.toFloat(), y.toFloat())) }
        return MapBounds(corners.maxOf { it.latitude }, corners.minOf { it.latitude }, corners.maxOf { it.longitude }, corners.minOf { it.longitude })
    }

    /** Where [bounds] lands on screen and the area a fit would frame it in, both in pixels; null before the map is up. */
    fun screenFraming(bounds: GeometryBounds): Pair<Rect, Rect>? {
        val map = map ?: return null
        val (width, height) = size ?: return null
        val corners = listOf(bounds.minLat to bounds.minLng, bounds.minLat to bounds.maxLng, bounds.maxLat to bounds.minLng, bounds.maxLat to bounds.maxLng)
            .map { (lat, lng) -> map.projection.toScreenLocation(LatLng(lat, lng)) }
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

    /** Flies to [center], keeping the zoom, bearing and pitch (`flyTo({ center })`). */
    fun flyTo(center: Coordinates) {
        map?.animateCamera(CameraUpdateFactory.newLatLng(LatLng(center.lat, center.lng)))
    }

    /** Centres on [center] at once, keeping everything else (`jumpTo`). */
    fun jumpTo(center: Coordinates) {
        map?.moveCamera(CameraUpdateFactory.newLatLng(LatLng(center.lat, center.lng)))
    }

    /** Flies to [center] at [zoom], keeping the bearing and pitch, centred above [bottomPadding]. */
    fun flyTo(center: Coordinates, zoom: Double) {
        val map = map ?: return
        val camera = map.cameraPosition
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(camera).target(LatLng(center.lat, center.lng)).zoom(zoom).build(),
            ),
        )
    }

    /** Fits [bounds] inside [padding] (pixels, obstruction included), no closer than [maxZoom]; [flat] levels the pitch, [north] the bearing. */
    fun fitBounds(bounds: GeometryBounds, padding: Padding, maxZoom: Double, durationMs: Int, flat: Boolean = false, north: Boolean = false) {
        val map = map ?: return
        val camera = CameraPosition.Builder(map.cameraPosition)
            .apply { if (flat) tilt(0.0) }
            .apply { if (north) bearing(0.0) }
            .padding(leftPadding.toDouble(), 0.0, rightPadding.toDouble(), bottomPadding.toDouble())
            .build()
        val latLngBounds = LatLngBounds.from(bounds.maxLat, bounds.maxLng, bounds.minLat, bounds.minLng)
        val edges = intArrayOf(padding.left.roundToInt(), padding.top.roundToInt(), padding.right.roundToInt(), padding.bottom.roundToInt())
        // A steep pitch can leave no camera that fits; fit flat and keep the pitch.
        val fitted = map.getCameraForLatLngBounds(latLngBounds, edges, camera.bearing, camera.tilt)
            ?: map.getCameraForLatLngBounds(latLngBounds, edges, camera.bearing, 0.0) ?: return
        // The fit's own padding is symmetric about the area above the sheet, so its target stays put under the map's padding.
        map.easeCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder(camera).target(fitted.target).zoom(minOf(fitted.zoom, maxZoom)).build(),
            ),
            durationMs,
        )
    }

    /** Zooms by [levels] about the visible centre, as the zoom buttons and the map's accessibility actions do. */
    fun zoomBy(levels: Double) {
        map?.animateCamera(CameraUpdateFactory.zoomBy(levels), ZOOM_STEP_MS)
    }

    /** Pans by a fraction of the visible map: [dx] east and [dy] south, each from -1 to 1. */
    fun panBy(dx: Float, dy: Float) {
        val map = map ?: return
        val (_, screen) = visibleCenter() ?: return
        val (width, height) = size ?: return
        val to = PointF(screen.x + dx * (width - startPadding).toFloat(), screen.y + dy * (height - bottomPadding).toFloat())
        val target = map.projection.fromScreenLocation(to)
        val shift = map.projection.fromScreenLocation(screen)
        val camera = map.cameraPosition.target ?: return
        map.animateCamera(CameraUpdateFactory.newLatLng(LatLng(camera.latitude + target.latitude - shift.latitude, camera.longitude + target.longitude - shift.longitude)), ZOOM_STEP_MS)
    }

    /** Turns the map by [degrees] clockwise, as Shift+arrows and Ctrl+drag do. */
    fun rotateBy(degrees: Double) {
        val map = map ?: return
        map.animateCamera(CameraUpdateFactory.bearingTo(map.cameraPosition.bearing + degrees), ZOOM_STEP_MS)
    }

    /** Tilts the map by [degrees], within MapLibre's pitch limits, as Shift+arrows and Shift+drag do. */
    fun tiltBy(degrees: Double) {
        val map = map ?: return
        map.animateCamera(CameraUpdateFactory.tiltTo((map.cameraPosition.tilt + degrees).coerceIn(0.0, map.maxPitch)), ZOOM_STEP_MS)
    }

    /** Faces north and lays the map flat, as the web's `resetNorth`. */
    fun resetNorth() {
        val map = map ?: return
        map.animateCamera(CameraUpdateFactory.newCameraPosition(CameraPosition.Builder(map.cameraPosition).bearing(0.0).tilt(0.0).build()))
    }

    internal fun rotationEnded() {
        snapPending = true
    }

    /** Runs once after a user's rotation settles (`snapRotation`), never after a programmatic move. */
    internal fun settled(map: MapLibreMap) {
        val camera = map.cameraPosition
        val target = camera.target ?: return
        onCameraIdle?.invoke(MapCamera(target.latitude, target.longitude, camera.zoom, camera.bearing, camera.tilt))
        if (!snapPending) return
        snapPending = false
        val bearing = rotationSnap?.invoke(camera.bearing, Coordinates(target.latitude, target.longitude)) ?: return
        map.easeCamera(CameraUpdateFactory.bearingTo(bearing), SNAP_EASE_MS)
    }

    /** Requires location permission to have been granted. Moves at [locateSpeed] (`locateMove`). */
    @SuppressLint("MissingPermission")
    fun followUserLocation(context: Context) {
        val map = map ?: return
        val style = map.style ?: return
        map.locationComponent.apply {
            if (!isLocationComponentActivated) {
                activateLocationComponent(LocationComponentActivationOptions.builder(context, style).build())
                addOnCameraTrackingChangedListener(trackingListener)
            }
            isLocationComponentEnabled = true
            locationShown = true
            val location = lastKnownLocation
            if (location == null) {
                cameraMode = CameraMode.TRACKING
                zoomWhileTracking(LOCATE_ZOOM)
            } else {
                setCameraMode(CameraMode.TRACKING, locateDurationMs(map, location.latitude, location.longitude), LOCATE_ZOOM, null, null, null)
            }
        }
        isFollowingUser = true
    }

    private fun locateDurationMs(map: MapLibreMap, lat: Double, lng: Double): Long = when (val move = locateMove(locateSpeed, lat, lng)) {
        is LocateMove.Jump -> 0
        is LocateMove.Fly -> move.durationMs ?: run {
            val camera = map.cameraPosition
            val from = camera.target ?: return@run 0L
            val (width, height) = size ?: return@run 0L
            flyToDurationMs(from.latitude, from.longitude, camera.zoom, lat, lng, LOCATE_ZOOM, width, height).toLong()
        }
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

    private val trackingListener = object : OnCameraTrackingChangedListener {
        override fun onCameraTrackingDismissed() {
            isFollowingUser = false
        }

        override fun onCameraTrackingChanged(currentMode: Int) {
            isFollowingUser = currentMode != CameraMode.NONE
        }
    }
}

@Composable
fun rememberMapCanvasState(initialCamera: () -> MapCamera) = remember { MapCanvasState(initialCamera) }

/**
 * The map. [layerVisibility] shows or hides style layers by id at runtime, without a style reload, after
 * every load; [dayNight] is the day/night overlay's state while the style draws one. [globeSky] is the sky around
 * the globe, null on a flat map. [seasons] turns the 3D objects' plants with the year. [runtimeLayers] are added
 * after every load and changed in place, without a style reload.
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
) {
    val context = LocalContext.current
    val currentVisibility by rememberUpdatedState(layerVisibility)
    val currentBuildings3d by rememberUpdatedState(buildings3d)
    val saved2dBuilding = remember {
        object {
            var style: Style? = null
            var maxZoom: Float = 15f
            var fillOpacity: Expression? = null
            var appliedShown: Boolean? = null
        }
    }
    val applyBuildings3d: (Style, Buildings3dControls?, Boolean) -> Unit = { styleObj, controls, shown ->
        state.buildings3d = shown
        if (controls != null && (saved2dBuilding.style !== styleObj || saved2dBuilding.appliedShown != shown)) {
            val layer3d = styleObj.getLayer(controls.layer)
            val roofEdge = styleObj.getLayer(BUILDING_ROOF_EDGE_LAYER)
            val layer2d = styleObj.getLayer(BUILDING_2D_LAYER) as? FillLayer
            if (layer2d != null && saved2dBuilding.style !== styleObj) {
                saved2dBuilding.maxZoom = layer2d.maxZoom
                saved2dBuilding.fillOpacity = layer2d.fillOpacity.expression
            }
            saved2dBuilding.style = styleObj
            saved2dBuilding.appliedShown = shown
            if (shown) {
                layer3d?.setProperties(PropertyFactory.visibility(Property.VISIBLE), *paintValues(controls.on))
                roofEdge?.setProperties(PropertyFactory.visibility(Property.VISIBLE))
                if (layer2d != null) {
                    layer2d.maxZoom = saved2dBuilding.maxZoom
                    saved2dBuilding.fillOpacity?.let { layer2d.setProperties(PropertyFactory.fillOpacity(it)) }
                }
            } else {
                layer3d?.setProperties(PropertyFactory.visibility(Property.NONE))
                roofEdge?.setProperties(PropertyFactory.visibility(Property.NONE))
                if (layer2d != null) {
                    layer2d.maxZoom = 24f
                    styleObj.setLayerPropertiesFromJson(BUILDING_2D_LAYER, BUILDING_2D_FLAT_JSON)
                }
            }
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val mapView = remember { MapInputView(context).apply { onCreate(null) } }
    val settler = remember { Handler(Looper.getMainLooper()) }
    val frameCap = remember(mapView) { FrameCap(mapView, lowEnd = context.isLowEndDevice()) }
    val powerSave = rememberPowerSaveMode()
    val thermal = rememberThermalTier()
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
            state.planView = null
            state.loadedStyle = null
            mapView.onDestroy()
        }
    }

    LaunchedEffect(mapView) {
        mapView.getMapAsync { map ->
            map.setMaxPitchPreference(MapCamera.MAX_PITCH)
            val initial = state.initialCamera()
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
                state.settled(map)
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
            state.map = map
        }
    }

    LaunchedEffect(state.map, style) {
        val map = state.map ?: return@LaunchedEffect
        if (style == null) return@LaunchedEffect
        state.loadedStyle = null
        state.clickableLayers = style.clickableLayers
        map.setIsolatedCollisionLayers(style.controls.isolatedCollisionLayers)
        map.setStyle(Style.Builder().fromJson(style.json)) { loaded ->
            map.terrainHazeColor = style.fogColor ?: Color.TRANSPARENT
            loaded.applyLayerVisibility(currentVisibility)
            applyBuildings3d(loaded, style.controls.buildings3d, currentBuildings3d)
            state.planView?.styleLoaded(style.globe)
            state.loadedStyle = LoadedStyle(loaded, style)
            LaunchTiming.mark("style loaded")
        }
    }

    LaunchedEffect(state.loadedStyle, terrain3d, objects3d) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val map = state.map ?: return@LaunchedEffect
        val source = loaded.source
        setMap3dTerrain(EngineTerrainMap(map, loaded.style), source.controls.terrain3d, terrain3d)
        map.setDecks(deckPlan(source.controls, source.deckPieces, terrain3d, objects3d, source.hdRoads)?.toDeckOptions())
        map.setTunnels(tunnelPlan(source.controls, terrain3d, objects3d, source.standard)?.toTunnelOptions())
    }

    val assets = LocalAppContainer.current.mapEngineAssets
    val reducedMotion = rememberReduceMotion()
    LaunchedEffect(state.loadedStyle, objects3d, seasons, reducedMotion) {
        val loaded = state.loadedStyle ?: return@LaunchedEffect
        val map = state.map ?: return@LaunchedEffect
        val shown = objectsShown(objects3d, loaded.source.standard)
        val target = map.cameraPosition.target
        val settings = if (shown) objectSettings(loaded.source.flavor == "dark", seasons, LocalDate.now(), target?.latitude ?: 0.0) else null
        val landmarks = landmarkSettings(
            loaded.source.controls.landmarks, { loaded.style.getSource(it) != null }, settings, loaded.source.mapStyle, reducedMotion,
        )
        map.setLandmarks(landmarks?.toLandmarkOptions())
        val models = if (shown) assets.modelPack() else null
        if (models == null || settings == null) {
            if (map.objects != null) map.setObjects(null)
            return@LaunchedEffect
        }
        map.setObjects(ObjectOptions(models).withDark(settings.dark).withSeasons(settings.seasons, settings.year).withOpacity(settings.opacity).withReducedMotion(reducedMotion))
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
        applyBuildings3d(loaded.style, loaded.source.controls.buildings3d, buildings3d)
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

    val wide = LocalLayoutMode.current.floating
    val floatingCard = rememberFloatingCard()
    // MapLibre's own "i" is a fixed bitmap; the app draws its attribution as a map control instead.
    LaunchedEffect(state.map) { state.map?.uiSettings?.isAttributionEnabled = false }

    state.isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    LaunchedEffect(state.map, state.bottomPadding, state.startPadding) {
        val start = state.startPadding.toDouble()
        state.map?.moveCamera(CameraUpdateFactory.paddingTo(if (state.isRtl) 0.0 else start, 0.0, if (state.isRtl) start else 0.0, state.bottomPadding.toDouble()))
    }

    var meshCredits by remember { mutableStateOf(emptyList<String>()) }
    DisposableEffect(mapView, state.map) {
        val map = state.map
        val listener = MapView.OnMeshCreditsChangedListener { meshCredits = map?.meshCredits?.toList().orEmpty() }
        mapView.addOnMeshCreditsChangedListener(listener)
        onDispose { mapView.removeOnMeshCreditsChangedListener(listener) }
    }

    Box(modifier) {
        AndroidView(factory = { mapView }, modifier = Modifier.fillMaxSize().then(rememberMapSemantics(state)))
        state.map?.let { map ->
            val density = LocalDensity.current
            // Beside the wide layout's card, else just above the sheet's peek; the 48 dp target overhangs the 32 dp disc.
            val card = if (wide) floatingCard.end + ATTRIBUTION_MARGIN else ATTRIBUTION_MARGIN
            val start = maxOf(card, with(density) { maxOf(state.guidanceStartPadding, state.shellStartPadding).toDp() } + ATTRIBUTION_MARGIN)
            val bottom = if (wide) ATTRIBUTION_MARGIN else ATTRIBUTION_MARGIN + with(density) { state.bottomInset.toDp() }
            AttributionControl(map, Modifier.align(Alignment.BottomStart).padding(start = start, bottom = bottom), googleMark = meshCredits.isNotEmpty())
        }
    }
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
            map.setRenderQuality(
                when (quality) {
                    RenderQuality.High -> MapLibreMap.RENDER_QUALITY_HIGH
                    RenderQuality.Balanced -> MapLibreMap.RENDER_QUALITY_BALANCED
                    RenderQuality.Battery -> MapLibreMap.RENDER_QUALITY_BATTERY
                },
            )
            map.setTerrainLoadMode(
                if (quality == RenderQuality.Battery) TerrainLoadMode.PERFORMANCE else TerrainLoadMode.BALANCED,
            )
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

private fun Context.isLowEndDevice(): Boolean {
    val activity = getSystemService(ActivityManager::class.java)
    val memory = ActivityManager.MemoryInfo().also(activity::getMemoryInfo)
    val performanceClass = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Build.VERSION.MEDIA_PERFORMANCE_CLASS else 0
    return isLowEndDevice(activity.isLowRamDevice, memory.totalMem, performanceClass)
}

private class EngineTerrainMap(private val map: MapLibreMap, private val style: Style) : TerrainMap {
    override fun hasSource(id: String) = style.getSource(id) != null

    override fun addTerrainSource(id: String, source: TerrainSource) {
        val tiles = TileSet("2.2.0", *source.tiles.toTypedArray()).apply {
            encoding = source.encoding
            maxZoom = source.maxzoom.toFloat()
            attribution = source.attribution
        }
        style.addSource(RasterDemSource(id, tiles, source.tileSize))
    }

    override fun removeSource(id: String) {
        style.removeSource(id)
    }

    override fun setTerrain(spec: TerrainSpec?) {
        style.setTerrain(spec?.let { Terrain(it.source, it.exaggeration.toFloat(), it.shading.toFloat()) })
    }

    override fun setCenterClampedToGround(clamped: Boolean) {
        map.centerClampedToGround = clamped
    }
}

private fun DeckPlan.toDeckOptions() = DeckOptions(detailSource)
    .withDeckSourceLayer(deckSourceLayer)
    .withDrawn(drawn)
    .withHdRoads(hdRoads)

private fun LandmarkSettings.toLandmarkOptions() = LandmarkOptions()
    .withSourceId(sourceId)
    .withSourceLayer(sourceLayer)
    .withDark(dark)
    .withOpacity(opacity)
    .withReducedMotion(reducedMotion)
    .withIndoorBuildings(indoorBuildings.toTypedArray())
    .withSurfaces(surfaces)

private fun TunnelPlan.toTunnelOptions() = TunnelOptions(tilesUrl, null, null, null, null, objects)

private fun LatLngBounds.toMapBounds() = MapBounds(latitudeNorth, latitudeSouth, longitudeEast, longitudeWest)

private fun MapCamera.toCameraPosition() = CameraPosition.Builder()
    .target(LatLng(lat, lng))
    .zoom(zoom)
    .bearing(bearing)
    .build()

/** A layer stays hidden while any of its groups is off. */
private fun Style.applyLayerVisibility(visibility: Map<String, Boolean>) {
    for ((id, visible) in visibility) {
        getLayer(id)?.setProperties(PropertyFactory.visibility(if (visible) Property.VISIBLE else Property.NONE))
    }
}
