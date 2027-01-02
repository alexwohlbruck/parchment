package app.parchment.components.map.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.widget.FrameLayout
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.location.rememberLiveLocation
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.rememberThermalTier
import app.parchment.lib.map.mapFrameCap
import app.parchment.components.map.accessibility.rememberMapSemantics
import app.parchment.components.map.markers.LiveFamily
import app.parchment.lib.indoor.IndoorFocus
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.map.interaction.placementModeFor
import app.parchment.services.transit.PortolanService
import dev.ressel.ResselApp
import dev.ressel.ResselMap
import dev.ressel.ResselSetup
import dev.ressel.ResselView
import dalvik.system.BaseDexClassLoader
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.delay

// Play splits the native libraries by ABI. Keep MapLibre on devices without the arm64 engine.
val resselEngine: OptionalMapEngine? =
    if ((Ressel::class.java.classLoader as? BaseDexClassLoader)?.findLibrary("ressel_ffi") != null) Ressel else null

/** Without a complete picture by then, the map shows what it has. */
private const val SETTLE_WAIT_MS = 10_000L

/** An engine that has not opened by then has not started. */
private const val OPEN_WAIT_MS = 20_000L

/** Ressel behind [MapEngine], for builds that carry its library. */
private object Ressel : OptionalMapEngine {
    @Composable
    override fun Canvas(state: MapCanvasState, scene: MapScene, onReady: (MapEngine) -> Unit, onFailed: () -> Unit, modifier: Modifier) {
        val context = LocalContext.current
        val container = LocalAppContainer.current
        val server by container.serverStore.selected.collectAsStateWithLifecycle()
        val ready by rememberUpdatedState(onReady)
        val failed by rememberUpdatedState(onFailed)
        var settled by remember { mutableStateOf(false) }
        var broken by remember { mutableStateOf(false) }

        val network = remember { ResselNetwork(container.mapHttpClient) }
        val host = remember(server) {
            settled = false
            val news = ResselNews(network, onSettled = { settled = true }, onFailed = { broken = true })
            val root = "${server.trimEnd('/')}/proxy/barrelman"
            val setup = ResselSetup(tiles = root, terrain = TERRAIN_ROOT, cache = File(context.cacheDir, "ressel").path)
            ResselHost(context, state, setup, news)
        }
        DisposableEffect(host) {
            onDispose {
                if (state.engine === host.engine) state.engine = null
                host.view.close()
            }
        }
        DisposableEffect(network) { onDispose { network.close() } }
        LifecycleStartEffect(host) {
            host.setMapVisible(true)
            onStopOrDispose { host.setMapVisible(false) }
        }

        LaunchedEffect(broken) { if (broken) failed() }
        LaunchedEffect(host) {
            delay(OPEN_WAIT_MS)
            if (host.view.map == null) broken = true
        }
        LaunchedEffect(host, host.opened, settled) {
            if (!host.opened || host.engine.isReady) return@LaunchedEffect
            if (!settled) delay(SETTLE_WAIT_MS)
            if (broken) return@LaunchedEffect
            host.engine.isReady = true
            ready(host.engine)
        }

        SideEffect { host.engine.imagery = scene.imagery }
        host.map?.let { map ->
            val settings by container.mapStore.settings.collectAsStateWithLifecycle()
            LaunchedEffect(map, settings.indoorMaps) {
                map.indoorMaps(settings.indoorMaps)
                if (!settings.indoorMaps) host.floors = null
            }
            // The engine reports its first camera before the app listens to it.
            LaunchedEffect(state.engine) { host.moved() }
            val floors = host.floors.takeIf { state.engine === host.engine }
            DisposableEffect(state, floors) {
                state.indoorFocus = floors
                onDispose { state.indoorFocus = null }
            }
            val saving by container.powerStore.saving.collectAsStateWithLifecycle()
            val connected by container.carConnected.collectAsStateWithLifecycle()
            // Keep the demo's 60 fps ceiling, with the phone's heat and connected-car limits.
            val fps = mapFrameCap(moving = false, gesture = host.touching, guiding = state.guidance != null,
                powerSave = saving, thermal = rememberThermalTier(), carConnected = connected).takeIf { it > 0 } ?: 60
            DisposableEffect(map, state, fps) {
                map.setPace(fps.toDouble(), Double.NaN, Double.NaN, Double.NaN, Double.NaN)
                state.guidanceFrameMs = 1000L / fps
                onDispose { state.guidanceFrameMs = 0L }
            }
            ResselSceneEffect(map, scene)
            ResselPartsEffect(map, scene, network = state.transitNetwork != null, guiding = state.guidance != null)
            ResselDrawingEffects(map, state)
            ResselDayNightEffect(map, state, scene.dayNight)
            ResselTransitEffects(map, state, PortolanService(container.api).proxyBase, dark = scene.dark)
            ResselMarkerEffects(map, state, dark = scene.dark)
            val guidance = state.guidance
            if (guidance == null) ResselPlaceEffect(map, state)
            else ResselGuidanceEffect(map, state, guidance)
        }

        // One wrapper per engine: a new server opens a new map.
        androidx.compose.runtime.key(host) {
            AndroidView(
                factory = { host },
                modifier = modifier
                    .onSizeChanged { if (state.engine === host.engine || state.size == null) state.size = it.width.toDouble() to it.height.toDouble() }
                    .then(rememberMapSemantics(state)),
            )
        }
    }
}

internal const val TERRAIN_ROOT = "https://tiles.mapterhorn.com"

private val MapScene.dark get() = style?.flavor == "dark"

@Composable
private fun ResselSceneEffect(map: ResselMap, scene: MapScene) {
    val language = LocalConfiguration.current.locales[0].language
    LaunchedEffect(map, language) { map.setLanguage("$language,local") }
    LaunchedEffect(map, scene.imagery) { map.setGround(groundJson(scene.imagery)) }
    LaunchedEffect(map, scene.style?.mapStyle, scene.dark, scene.imagery) { scene.style?.let { map.demoTheme(it.mapStyle, scene.dark) } }
    LaunchedEffect(map, scene.terrain3d) { map.setTerrain(scene.terrain3d) }
    LaunchedEffect(map, scene.shadows) { map.setShadows(scene.shadows != ShadowMode.Off) }
}

/** The parts of the map the settings switch; while the transit [network] draws the stops, the map's own stand down. */
@Composable
private fun ResselPartsEffect(map: ResselMap, scene: MapScene, network: Boolean, guiding: Boolean) {
    val parts = partsJson(scene.labels, scene.buildings3d, scene.objects3d, network, guiding)
    LaunchedEffect(map, parts) { map.showParts(parts) }
}

/** The user's own position, once Locate has turned it on. */
@Composable
private fun ResselPlaceEffect(map: ResselMap, state: MapCanvasState) {
    val shown = state.locationShown
    val dot = MaterialTheme.colorScheme.primary.toArgb()
    LaunchedEffect(map, shown, dot) { if (shown) map.showPlace(false, dot.rgba(), WHITE, false) else map.hidePlace() }
    if (!shown) return
    val fix = rememberLiveLocation()
    LaunchedEffect(map, fix) {
        fix?.let {
            map.placeFix(
                it.longitude, it.latitude,
                if (it.hasAccuracy()) it.accuracy.toDouble() else Double.NaN,
                if (it.hasSpeed()) it.speed.toDouble() else Double.NaN,
                if (it.hasBearing()) it.bearing.toDouble() else Double.NaN,
            )
        }
    }
    val compass = LocalAppContainer.current.compassService
    DisposableEffect(compass) {
        val release = compass.acquire()
        onDispose { release() }
    }
    val reading by compass.reading.collectAsStateWithLifecycle()
    LaunchedEffect(map, reading.heading) { map.placeHeading(reading.heading ?: Double.NaN, reading.accuracy ?: Double.NaN) }
}

/** The library's news, passed on to the main thread. */
private class ResselNews(private val network: ResselNetwork, private val onSettled: () -> Unit, private val onFailed: () -> Unit) : ResselApp {
    private val main = Handler(Looper.getMainLooper())
    private val cameraWaiting = AtomicBoolean()
    lateinit var host: ResselHost

    override fun fetch(map: ResselMap, id: Long, own: Boolean, url: String) = network.fetch(map, id, url)
    override fun cancel(id: Long) = network.cancel(id)

    override fun event(name: String, about: String) {
        when (name) {
            // Several a frame may come; one look at the camera then does for all.
            "camera" -> if (cameraWaiting.compareAndSet(false, true)) main.post {
                cameraWaiting.set(false)
                host.moved()
            }
            "events" -> main.post { host.happened(about) }
            "floors" -> main.post { host.floors = readResselFloors(about) }
            "settled" -> main.post { onSettled() }
            "failed" -> {
                android.util.Log.w("Ressel", "failed: $about")
                main.post { onFailed() }
            }
            "mistake", "refused" -> android.util.Log.w("Ressel", "$name: $about")
        }
    }
}

/** The library's view with the touches the app watches, and its events turned into the state's. */
@SuppressLint("ViewConstructor")
private class ResselHost(context: Context, private val state: MapCanvasState, setup: ResselSetup, news: ResselNews) : FrameLayout(context) {
    val view = ResselView(context, setup, news)
    val engine = ResselMapEngine(view, state, resources.displayMetrics.density)
    private val start: MapCamera = state.currentCamera() ?: state.initialCamera()
    private val density = resources.displayMetrics.density

    var map: ResselMap? by mutableStateOf(null)
        private set
    val opened get() = map != null
    private var turnedFrom = start.bearing
    var touching by mutableStateOf(false)
        private set
    private var started = false

    fun setMapVisible(value: Boolean) {
        if (!value) touching = false
        started = value
        map?.show(value)
    }

    init {
        news.host = this
        addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        view.whenOpen {
            it.jump(start.lng, start.lat, start.zoom, start.bearing, start.pitch)
            it.paceRoads()
            it.show(started)
            map = it
        }
        state.density = density
    }

    /** Kept until this map takes over from another engine's. */
    var floors: IndoorFocus? by mutableStateOf(null)

    /** Whether the app still listens to this map: not before it takes over, nor after. */
    private val drawing get() = state.engine === engine

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!drawing) return false
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) touching = false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            touching = true
            val mouse = event.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE
            state.placement = placementModeFor(mouse)
            state.onGestureStart?.invoke(mouse)
        }
        state.touchObserver?.invoke(event)
        return super.dispatchTouchEvent(event)
    }

    fun moved() {
        if (!drawing) return
        val camera = engine.camera ?: return
        state.bearing = camera.bearing.toFloat()
        state.pitch = camera.pitch.toFloat()
        state.cameraMoves++
    }

    fun happened(json: String) {
        if (!drawing) return
        for (event in readResselEvents(json)) when (event) {
            is ResselEvent.CameraStart -> {
                turnedFrom = engine.camera?.bearing ?: turnedFrom
                state.isMoving = true
                if (event.byPerson) {
                    state.gestureSinceIdle = true
                    state.isFollowingUser = false
                    state.onUserGesture?.invoke()
                }
            }
            is ResselEvent.CameraEnd -> {
                moved()
                state.isMoving = false
                state.lastMoveByUser = state.gestureSinceIdle
                state.gestureSinceIdle = false
                state.cameraIdles++
                if (event.byPerson && engine.camera?.bearing != turnedFrom) state.rotationEnded()
                state.settled()
            }
            is ResselEvent.Tap -> state.tapped(event, PointF(event.x * density, event.y * density))
            is ResselEvent.Press -> state.pressed(event, PointF(event.x * density, event.y * density))
        }
    }

    private fun MapCanvasState.pressed(press: ResselEvent.Press, screen: PointF) {
        if (onCanvasLongPress?.invoke(press.at, screen) == true) return
        val onPress = onContextMenu ?: return
        performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        onPress(press.at, screen, false)
    }
}

/** The order MapLibre's taps are answered in, for what this engine draws. */
private fun MapCanvasState.tapped(tap: ResselEvent.Tap, screen: PointF) {
    if (onDismissTap?.invoke() == true) return
    onToolTap?.let { return it(tap.at, screen) }
    if (onCanvasTap?.invoke(tap.at, screen) == true) return
    if (photoDotsOnly) return
    onMapTap?.let { return it(tap.poi, tap.poiAt ?: tap.at) }
    LiveFamily.entries.reversed().forEach { family ->
        tap.hit(family.overlay)?.let { id -> liveMarkTaps[family]?.let { return it(id) } }
    }
    if (onPriorityTap?.invoke(screen) == true || transitNetwork?.tapped(tap) == true) return
    if (tap.onOwnPlace) onUserDotTap?.let { return it() }
    tap.hit(SEARCH_OVERLAY)?.let { id -> onSearchResultTap?.let { return it(id) } }
    (tap.hit(COLLECTION_OVERLAY) ?: tap.hit(SAVED_OVERLAY))?.let(savedPlaceLookup::get)?.let { place -> onSavedPlaceTap?.let { return it(place) } }
    tap.hit(VEHICLES_OVERLAY)?.let { id -> transitVehicles?.onTap?.let { return it(id) } }
    tap.hit(RECENTS_OVERLAY)?.let { id -> onRecentPlaceTap?.let { return it(id) } }
    tap.poi?.let { onPoiTap?.invoke(it, tap.poiAt ?: tap.at) }
}
