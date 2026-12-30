package app.parchment.wear.components.map

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.SwipeToDismissBoxDefaults
import androidx.wear.compose.material3.MaterialTheme
import app.parchment.components.map.engine.ResselNetwork
import app.parchment.components.map.engine.demoTheme
import app.parchment.components.map.engine.indoorMaps
import app.parchment.components.map.engine.sceneParts
import app.parchment.lib.geo.distanceMeters
import app.parchment.lib.map.*
import app.parchment.lib.watch.watchScene
import app.parchment.types.Coordinates
import app.parchment.wear.components.placeIcon
import app.parchment.wear.container
import app.parchment.wear.lib.guidance.GuideCamera
import app.parchment.wear.services.location.MapFix
import app.parchment.wear.stores.ImageStore
import dalvik.system.BaseDexClassLoader
import dev.ressel.*
import java.nio.ByteBuffer
import kotlinx.coroutines.delay
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient

private val client by lazy { OkHttpClient() }

@Composable
internal fun WatchRessel(
    state: MapCameraState, content: MapContent, fix: MapFix?, images: ImageStore, metric: Boolean, modifier: Modifier,
    interactive: Boolean, selected: String?, select: (String?) -> Unit, longPress: (() -> Unit)?, guide: GuideCamera?,
): Boolean {
    val context = LocalContext.current
    val phone by context.container.store.phone.collectAsStateWithLifecycle()
    val session by context.container.sessions.session.collectAsStateWithLifecycle()
    val scene = phone.watchScene(session, context.container.signInServer) ?: return false
    if ((context.classLoader as? BaseDexClassLoader)?.findLibrary("ressel_ffi") == null) return false
    var failed by remember(scene.server) { mutableStateOf(false) }
    if (failed) return false
    val dark = when (phone?.settings?.appearance) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val host = LocalView.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val density = LocalDensity.current.density
    val onSelect by rememberUpdatedState(select)
    val onPress by rememberUpdatedState(longPress)
    key(scene.server, state) {
        var map by remember { mutableStateOf<ResselMap?>(null) }
        val network = remember { ResselNetwork(client) }
        val main = remember { Handler(Looper.getMainLooper()) }
        val view = remember {
            val setup = ResselSetup(scene.server.trimEnd('/') + "/proxy/barrelman", "https://tiles.mapterhorn.com")
            ResselView(context, setup, object : ResselApp {
                override fun fetch(map: ResselMap, id: Long, own: Boolean, url: String) = network.fetch(map, id, url)
                override fun cancel(id: Long) = network.cancel(id)
                override fun event(name: String, about: String) {
                    if (name == "failed") main.post { failed = true }
                    if (name == "events") main.post {
                        val engine = map ?: return@post
                        val events = runCatching { Json.parseToJsonElement(about).jsonArray }.getOrNull() ?: return@post
                        for (entry in events) {
                            val event = entry.jsonObject
                            when (event["type"]?.jsonPrimitive?.content) {
                                "camerastart" -> if (event["cause"]?.jsonPrimitive?.content == "person") state.following = false
                                "cameraend" -> {
                                    val camera = runCatching { Json.parseToJsonElement(engine.camera()).jsonObject }.getOrNull() ?: continue
                                    state.settled(WorldCamera.centredOn(camera.getValue("lat").jsonPrimitive.double,
                                        camera.getValue("lon").jsonPrimitive.double, camera.getValue("zoom").jsonPrimitive.double + ENGINE_ZOOM_OFFSET))
                                }
                                "press" -> onPress?.invoke()
                                "tap" -> onSelect((event["hits"] as? JsonArray)?.firstOrNull {
                                    it.jsonObject["source"]?.jsonPrimitive?.content == "watch-pins"
                                }?.jsonObject?.get("key")?.jsonPrimitive?.content)
                            }
                        }
                    }
                }
            })
        }
        DisposableEffect(view, lifecycle) {
            val observer = LifecycleEventObserver { _, _ -> map?.show(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
            lifecycle.addObserver(observer)
            view.whenOpen { engine ->
                map = engine
                engine.show(lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                engine.paceRoads()
                engine.setLanguage("${java.util.Locale.getDefault().language},local")
                engine.setPace(30.0, Double.NaN, Double.NaN, Double.NaN, Double.NaN)
                state.nativeMove = { camera, ms ->
                    val at = coordinatesOf(WorldPoint(camera.x, camera.y))
                    engine.cover(0.0, 0.0, 0.0, 0.0, false, 0.0)
                    if (ms == 0) engine.jump(at.lng, at.lat, camera.zoom - ENGINE_ZOOM_OFFSET, 0.0, 0.0)
                    else engine.go(at.lng, at.lat, camera.zoom - ENGINE_ZOOM_OFFSET, 0.0, 0.0, ms / 1000.0)
                }
                state.nativeZoom = { z, ms -> state.moveTo(state.camera.copy(zoom = z), ms) }
                if (state.placed) state.moveTo(state.camera)
                state.credits = listOf("© OpenStreetMap contributors", "Mapterhorn")
            }
            onDispose {
                lifecycle.removeObserver(observer)
                state.nativeMove = null
                state.nativeZoom = null
                map = null
                view.close()
                network.close()
                main.removeCallbacksAndMessages(null)
            }
        }
        LaunchedEffect(view) { delay(20_000); if (map == null) failed = true }
        LaunchedEffect(map, scene, dark) {
            val engine = map ?: return@LaunchedEffect
            engine.demoTheme(scene.theme, dark)
            engine.setTerrain(scene.terrain)
            engine.indoorMaps(scene.indoor)
            engine.setShadows(scene.shadows)
        }
        LaunchedEffect(map, scene, guide != null) {
            map?.showParts(sceneParts(scene.buildings, scene.trees, scene.places, scene.roads, scene.poi, scene.transit,
                network = false, guiding = guide != null))
        }
        val dot = guide?.let { MapFix(it.lat, it.lng, headingDeg = it.heading?.toFloat()) } ?: fix
        LaunchedEffect(map, dot, state.following, guide) {
            val engine = map ?: return@LaunchedEffect
            if (dot == null) return@LaunchedEffect engine.hidePlace()
            engine.showPlace(guide != null, 0x007affffL, 0xffffffffL, false)
            engine.placePose(dot.lng, dot.lat, dot.headingDeg?.toDouble() ?: 0.0, -1L, 0.0)
            if (!state.following) return@LaunchedEffect
            if (guide == null) state.moveTo(WorldCamera.centredOn(dot.lat, dot.lng, if (state.placed) state.zoom else MapContent.FOCUS_ZOOM))
            else {
                engine.cover((2 * guide.focal - 1).coerceAtLeast(0.0) * view.height / density, 0.0, 0.0, 0.0, false, 0.0)
                engine.jump(guide.lng, guide.lat, guide.zoom, guide.bearing, 0.0)
            }
        }
        val line = remember(content.route) { content.route.map { Coordinates(it[1], it[0]) } }
        val distances = remember(line) { line.zipWithNext(::distanceMeters).runningFold(0.0, Double::plus) }
        LaunchedEffect(map, line, content.trail) {
            val engine = map ?: return@LaunchedEffect
            fun draw(id: Long, points: List<Coordinates>) {
                if (points.size < 2) return engine.dropRoute(id)
                engine.putRoute(id, buildJsonObject {
                    put("path", JsonArray(points.map { JsonArray(listOf(JsonPrimitive(it.lng), JsonPrimitive(it.lat))) }))
                    if (id == 1L) put("along", JsonArray(distances.map { JsonPrimitive(it) }))
                }.toString())
            }
            draw(1L, line)
            draw(2L, content.trail)
        }
        LaunchedEffect(map, line, dot, state.following) {
            if (line.size < 2) return@LaunchedEffect
            val at = dot?.takeIf { state.following || guide != null }?.let { Coordinates(it.lat, it.lng) }
            val i = if (at == null) 0 else line.indices.minByOrNull { distanceMeters(at, line[it]) } ?: 0
            map?.setProgress(1L, distances[i])
        }
        val accent = MaterialTheme.colorScheme.primary
        val ink = MaterialTheme.colorScheme.onPrimary
        val icons = HashMap<String?, androidx.compose.ui.graphics.painter.Painter>()
        content.pins.map { it.kind }.distinct().forEach { icons[it] = rememberVectorPainter(placeIcon(it)) }
        LaunchedEffect(map, content.pins, selected, accent, ink) {
            val engine = map ?: return@LaunchedEffect
            engine.closeOverlay("watch-pins")
            if (content.pins.isEmpty()) return@LaunchedEffect
            val pins = content.pins.sortedBy { it.id == selected }.mapIndexed { i, pin ->
                val name = "pin-$i"
                val avatar = pin.avatarKey?.let { images.bitmap(it) }
                val bitmap = MapOverlays.pinBitmap(density, MapOverlays.pinColour(pin, accent), ink, icons[pin.kind], avatar)
                val bytes = ByteBuffer.allocate(bitmap.byteCount)
                bitmap.copyPixelsToBuffer(bytes)
                engine.putPicture(name, bitmap.width.toLong(), bitmap.height.toLong(), density.toDouble(), bytes.array(), false)
                bitmap.recycle()
                buildJsonObject {
                    put("type", "Feature")
                    put("id", pin.id)
                    putJsonObject("properties") { put("id", pin.id); put("picture", name) }
                    putJsonObject("geometry") {
                        put("type", "Point")
                        put("coordinates", JsonArray(listOf(JsonPrimitive(pin.lng), JsonPrimitive(pin.lat))))
                    }
                }
            }
            engine.openOverlay("watch-pins", """{"slot":"label","key":"id","points":{"icon":["get","picture"],"whenCrowded":"show"}}""")
            engine.setOverlay("watch-pins", JsonArray(pins).toString())
        }
        BoxWithConstraints(modifier) {
            val viewport = Viewport(constraints.maxWidth.toDouble(), constraints.maxHeight.toDouble(), 256.0 * density)
            LaunchedEffect(viewport) {
                state.viewport = viewport
                if (!state.placed) content.initialCamera(viewport, 28.0 * density)?.let { state.moveTo(it) }
            }
            val label = mapDescription(content, selected, fix, state, viewport)
            val edge = with(LocalDensity.current) { SwipeToDismissBoxDefaults.EdgeWidth.toPx() }
            val rotary = Modifier.rotaryZoom(state, context.packageManager.hasSystemFeature(LOW_RES_ROTARY), false, host)
            AndroidView(factory = { MapFrame(it, if (interactive) edge else Float.MAX_VALUE).apply { addView(view) } },
                modifier = Modifier.matchParentSize().then(if (interactive) rotary else Modifier).semantics { contentDescription = label },
                update = { view.setOnTouchListener { _, _ -> !interactive } })
        }
    }
    return true
}
