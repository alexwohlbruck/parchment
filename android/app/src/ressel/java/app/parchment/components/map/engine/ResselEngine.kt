package app.parchment.components.map.engine

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.MotionEvent
import android.view.SurfaceHolder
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.parchment.AppContainer
import app.parchment.LocalAppContainer
import app.parchment.components.location.rememberLiveLocation
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.accessibility.rememberMapSemantics
import app.parchment.components.map.markers.LiveFamily
import app.parchment.components.shell.LaunchTiming
import app.parchment.lib.map.MapCamera
import app.parchment.lib.map.ShadowMode
import app.parchment.lib.map.interaction.placementModeFor
import app.parchment.services.transit.PortolanService
import dev.ressel.ResselAhead
import dev.ressel.ResselApp
import dev.ressel.ResselMap
import dev.ressel.ResselSetup
import dev.ressel.ResselView
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

val resselEngine: OptionalMapEngine? = Ressel

private const val TAG = "Ressel"

/** Without word of drawn ground, the map shows this long after its first frame, or this long after it opened. */
private const val FRAME_WAIT_MS = 300L
private const val GROUND_WAIT_MS = 1_500L

/** An engine that has not opened this long after it got its surface has not started. */
private const val OPEN_WAIT_MS = 20_000L

/** Nor has one that Android gives no surface; the map before stays meanwhile. */
private const val SURFACE_WAIT_MS = 60_000L

/** A map opened ahead that no screen has taken by then is closed. */
private const val AHEAD_WAIT_MS = 15_000L

/** The view is kept for the next start once it has rested this long. */
private const val KEEP_VIEW_MS = 1_000L

/** Ressel behind [MapEngine], for builds that carry its library. */
private object Ressel : OptionalMapEngine {
    override fun prepare() {
        thread(name = "ressel-load") {
            // Its library loads with the class. A failure comes again, and is told, when the map opens.
            runCatching { Class.forName("dev.ressel.Native") }
            LaunchTiming.mark("engine loaded")
        }
    }

    // The main thread alone.
    private var early: EarlyMap? = null

    override fun openAhead(context: Context, container: AppContainer) {
        if (early != null) return
        val opened = EarlyMap(context, container, LastView.read(context) ?: return)
        early = opened
        Handler(Looper.getMainLooper()).postDelayed({ if (early === opened) dropAhead() }, AHEAD_WAIT_MS)
    }

    override fun dropAhead() {
        early?.close()
        early = null
    }

    /** The map opened ahead, if it is the one [setup] asks for. */
    private fun takeEarly(setup: ResselSetup): EarlyMap? {
        val opened = early?.takeIf { it.setup == setup && !it.news.broken }
        if (opened == null) dropAhead()
        early = null
        return opened
    }

    @Composable
    override fun Canvas(state: MapCanvasState, scene: MapScene, onReady: (MapEngine) -> Unit, onShown: (MapEngine) -> Unit, onFailed: () -> Unit, modifier: Modifier) {
        val context = LocalContext.current
        val container = LocalAppContainer.current
        val server by container.serverStore.selected.collectAsStateWithLifecycle()
        val ready by rememberUpdatedState(onReady)
        val shown by rememberUpdatedState(onShown)
        val failed by rememberUpdatedState(onFailed)

        val look by rememberUpdatedState(scene.look(LocalConfiguration.current.locales[0].language, network = state.transitNetwork != null))
        val host = remember(server) {
            val setup = resselSetup(context, "${server.trimEnd('/')}/proxy/barrelman")
            val opened = takeEarly(setup)
            val news = opened?.news ?: ResselNews(ResselNetwork(container.mapHttpClient))
            val view = if (opened != null) ResselView(context, opened.ahead) else ResselView(context, setup, news)
            ResselHost(context, state, setup.tiles, view, news, opened?.last) { look }
        }
        val broken = host.news.broken
        val drew = host.news.drew
        DisposableEffect(host) {
            onDispose {
                if (state.engine === host.engine) state.engine = null
                host.news.network.close()
                host.view.close()
            }
        }
        LifecycleStartEffect(host) {
            host.view.whenOpen { it.show(true) }
            onStopOrDispose { host.view.map?.show(false) }
        }

        LaunchedEffect(host, broken) { if (broken) failed() }
        val lifecycle = LocalLifecycleOwner.current.lifecycle
        LaunchedEffect(host, host.hasSurface) {
            // Off the screen there is no surface, so that time doesn't count.
            lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                delay(if (host.hasSurface) OPEN_WAIT_MS else SURFACE_WAIT_MS)
                if (!host.isOpen) {
                    Log.w(TAG, "did not open in time: ${host.about()}")
                    host.news.broken = true
                }
            }
        }
        LaunchedEffect(host, host.isOpen) {
            if (!host.isOpen) return@LaunchedEffect
            host.engine.isReady = true
            ready(host.engine)
        }
        // A map opened ahead may be ready before it has anything to draw on.
        LaunchedEffect(host, host.isOpen, host.hasSurface, drew) {
            if (!host.isOpen || !host.hasSurface || host.tookOver) return@LaunchedEffect
            when (drew) {
                Drew.Nothing -> delay(GROUND_WAIT_MS)
                Drew.Frame -> delay(FRAME_WAIT_MS)
                Drew.Ground -> Unit
            }
            if (host.news.broken) return@LaunchedEffect
            Log.i(TAG, "taking over, drew $drew")
            LaunchTiming.mark("map shows")
            host.tookOver = true
            shown(host.engine)
        }

        LaunchedEffect(host) {
            snapshotFlow { listOf(host.tookOver, look, state.cameraIdles) }.collectLatest {
                delay(KEEP_VIEW_MS)
                host.lastView(context, look)?.let { withContext(Dispatchers.IO) { it.write(context) } }
            }
        }

        SideEffect { host.engine.imagery = scene.imagery }
        host.map?.let { map ->
            LaunchedEffect(map, look) { host.dress(map, look) }
            ResselDrawingEffects(map, state)
            ResselDayNightEffect(map, state, scene.dayNight)
            ResselTransitEffects(map, state, PortolanService(container.api).proxyBase, dark = scene.dark)
            ResselMarkerEffects(map, state, dark = scene.dark)
            ResselPlaceEffect(map, state)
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

private const val TERRAIN_ROOT = "https://tiles.mapterhorn.com"

private fun resselSetup(context: Context, tiles: String) =
    ResselSetup(tiles = tiles, terrain = TERRAIN_ROOT, cache = File(context.cacheDir, "ressel").path)

private val MapScene.dark get() = variant?.flavor == "dark"

/** Everything the settings decide about the drawn map. [parts] leaves the stops to the transit network while that draws. */
@Serializable
internal data class Look(val language: String, val ground: String, val theme: String?, val dark: Boolean, val terrain: Boolean, val shadows: Boolean, val parts: String)

private fun MapScene.look(language: String, network: Boolean) =
    Look("$language,local", groundJson(imagery), variant?.mapStyle, dark, terrain3d, shadows != ShadowMode.Off, partsJson(labels, buildings3d, objects3d, hdRoads, network))

/** Gives the map what [look] has other than [before]. */
private fun ResselMap.dress(look: Look, before: Look?) {
    if (look.language != before?.language) setLanguage(look.language)
    if (look.ground != before?.ground) setGround(look.ground)
    // A new ground needs the theme again.
    val themed = before != null && look.ground == before.ground && look.theme == before.theme && look.dark == before.dark
    if (!themed) look.theme?.let { setTheme(it, look.dark) }
    if (look.terrain != before?.terrain) setTerrain(look.terrain)
    if (look.shadows != before?.shadows) setShadows(look.shadows)
    if (look.parts != before?.parts) showParts(look.parts)
}

/** The map as [last] showed it, opened before there is a view for it. */
private class EarlyMap(context: Context, container: AppContainer, val last: LastView) {
    val setup = resselSetup(context, last.tiles)
    val news = ResselNews(ResselNetwork(container.mapHttpClient))
    private val sameScreen = last.fits(context)

    /** The block runs on a thread of the library's, and again for a map it has to open anew. */
    val ahead = ResselAhead(context, setup, news) { map ->
        LaunchTiming.mark("engine open ahead")
        map.dress(last.look, before = null)
        map.jump(last.lng, last.lat, last.zoom, last.bearing, last.pitch)
        // Loading starts with the size; a wrong one would load twice.
        if (sameScreen) map.resize(last.width / last.density, last.height / last.density, last.density)
    }

    fun close() {
        news.network.close()
        ahead.close()
    }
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

/** What of the map is on the screen. */
private enum class Drew { Nothing, Frame, Ground }

/** The library's news, passed on to the main thread. */
private class ResselNews(val network: ResselNetwork) : ResselApp {
    private val main = Handler(Looper.getMainLooper())
    private val cameraWaiting = AtomicBoolean()

    /** The view that shows the map; none yet for one opened ahead. */
    @Volatile var host: ResselHost? = null

    // Written on the main thread.
    var drew by mutableStateOf(Drew.Nothing)
        private set
    var broken by mutableStateOf(false)

    override fun fetch(map: ResselMap, id: Long, own: Boolean, url: String) = network.fetch(map, id, url)
    override fun cancel(id: Long) = network.cancel(id)

    override fun event(name: String, about: String) {
        when (name) {
            "start" -> readResselStart(about)?.let { (step, ms) ->
                LaunchTiming.mark("engine $step (own clock $ms)")
                if (step == "frame") drew(Drew.Frame)
                if (step == "ground") drew(Drew.Ground)
            }
            // Several a frame may come; one look at the camera then does for all.
            "camera" -> if (cameraWaiting.compareAndSet(false, true)) main.post {
                cameraWaiting.set(false)
                host?.moved()
            }
            "events" -> main.post { host?.happened(about) }
            "settled" -> {
                LaunchTiming.mark("settled")
                drew(Drew.Ground)
            }
            "failed" -> {
                Log.w(TAG, "failed: $about")
                main.post { broken = true }
            }
            "mistake", "refused" -> Log.w(TAG, "$name: $about")
        }
    }

    private fun drew(what: Drew) = main.post { if (what > drew) drew = what }
}

/** The library's view with the touches the app watches, and its events turned into the state's. */
@SuppressLint("ViewConstructor")
private class ResselHost(
    context: Context,
    private val state: MapCanvasState,
    private val tiles: String,
    val view: ResselView,
    val news: ResselNews,
    /** What the map was opened with, if that was before this view. */
    private val opened: LastView?,
    look: () -> Look,
) : FrameLayout(context) {
    val engine = ResselMapEngine(view, state, resources.displayMetrics.density)
    private val start: MapCamera = state.currentCamera() ?: state.initialCamera()
    private val density = resources.displayMetrics.density

    var map: ResselMap? by mutableStateOf(null)
        private set
    val isOpen get() = map != null
    /** Whether the engine has something to draw on. */
    var hasSurface by mutableStateOf(false)
        private set
    var tookOver by mutableStateOf(false)
    /** Whether no other map lies underneath to take the touches while this one opens. */
    private val alone = state.engine == null && state.map == null
    private var dressed: Look? = null
    private var turnedFrom = start.bearing

    /** What an engine that does not open waits for. */
    fun about() = "surface ${view.holder.surface.isValid}, attached ${view.isAttachedToWindow}, " +
        "size ${view.width}x${view.height} in ${width}x$height, window ${view.windowVisibility}, shown ${view.isShown}"

    init {
        news.host = this
        Log.i(TAG, "chosen, waiting for a surface")
        postDelayed({ if (!hasSurface) Log.w(TAG, "still no surface: ${about()}") }, 10_000)
        view.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                Log.i(TAG, "surface ready")
                LaunchTiming.mark("surface")
                hasSurface = true
            }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
            override fun surfaceDestroyed(holder: SurfaceHolder) {
                hasSurface = false
            }
        })
        addView(view, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        view.whenOpen {
            Log.i(TAG, "open")
            LaunchTiming.mark("engine open")
            it.setGestures(NO_SNAPPING)
            // Before its size, which starts the first frame: that one is in the right colours then.
            // A map opened anew has what it was opened with again, no more.
            dressed = opened?.look
            dress(it, look())
            if (opened?.isAt(start) != true) it.jump(start.lng, start.lat, start.zoom, start.bearing, start.pitch)
            map = it
        }
        state.density = density
    }

    /** Gives [map] what changed since the last time. */
    fun dress(map: ResselMap, look: Look) {
        map.dress(look, dressed)
        dressed = look
    }

    /** What the next start opens with, once this map shows. */
    fun lastView(context: Context, look: Look): LastView? {
        val at = engine.camera?.takeIf { tookOver && view.width > 0 && view.height > 0 } ?: return null
        return LastView.of(context, tiles, at, look, view.width, view.height)
    }

    /** Whether the app still listens to this map: not before it takes over, nor after. */
    private val drawing get() = state.engine === engine

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN && (drawing || alone)) LaunchTiming.mark("first touch")
        // The library keeps touches that come before it is open.
        if (!drawing) return alone && !tookOver && super.dispatchTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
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
        val events = readResselEvents(json)
        if (events.any { it is ResselEvent.CameraStart && it.byPerson }) LaunchTiming.mark("first touch answered")
        if (!drawing) return
        for (event in events) when (event) {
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
