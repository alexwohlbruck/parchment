package app.parchment.components.map.markers

import android.graphics.Bitmap
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.map.MapCanvasState
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.components.ui.t
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.identity.nameInitials
import app.parchment.lib.layers.FRIENDS_LAYER
import app.parchment.lib.layers.isLayerVisible
import app.parchment.lib.map.motion.MarkerPace
import app.parchment.lib.map.motion.MotionSample
import app.parchment.lib.map.motion.MotionTrack
import app.parchment.lib.map.motion.MovementInterpolation
import app.parchment.lib.time.formatTimeAgo
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.stores.friends.FriendPosition
import app.parchment.types.Coordinates
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import java.text.NumberFormat
import java.time.Instant
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private const val PLATE_DP = 28
private const val MIN_STEP_MS = 16L
private const val ACCURACY_SHOWN_OVER_M = 30.0

/**
 * The web's friend-locations-layer.ts: one live plate per friend sharing with the user while the Friends layer is on.
 * A plate's coordinate changes only when a new sample arrives, gliding there and dead-reckoning briefly while it has
 * drifted half a pixel, then sleeping.
 */
@Composable
fun FriendMarkers(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val permissions by container.authStore.permissions.collectAsStateWithLifecycle()
    val positions by container.friendLocationsStore.mapPositions.collectAsStateWithLifecycle()
    val tick by container.locationSharingStore.tick.collectAsStateWithLifecycle()
    val shown = (container.friendsFixture || library.isLayerVisible(FRIENDS_LAYER)) && remember(permissions) { container.canReadSocial() }
    LaunchedEffect(shown) { if (shown) container.friendLocationsStore.hydrate() }
    if (!shown) return
    val reduceMotion = rememberReduceMotion()
    val marks = positions.values.mapNotNull { position ->
        key(position.friendHandle.lowercase()) { friendMark(state, position, tick, reduceMotion) }
    }
    val pulseKey = positions.values.filterNot { it.isStale(tick) }.maxOfOrNull { it.updatedAt }
    LiveMarks(state, LiveFamily.Friends, marks, pulseKey) { id ->
        positions.values.firstOrNull { it.friendHandle.lowercase() == id }?.let { navigator.navigate(Route.FriendDetail(it.friendHandle)) }
    }
}

@Composable
private fun friendMark(state: MapCanvasState, position: FriendPosition, now: Long, reduceMotion: Boolean): LiveMark? {
    val translate = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val drawn = rememberGlide(state, position, reduceMotion) ?: return null
    val avatar = rememberAvatar(position.friendPicture)
    val stale = position.isStale(now)
    val location = position.location
    val ago = formatTimeAgo(Instant.ofEpochMilli(position.updatedAt), translate, Instant.ofEpochMilli(now))
    val status = listOfNotNull(
        "${t(if (stale) "general.lastSeen" else "general.updated")} $ago",
        location.accuracy?.takeIf { it > ACCURACY_SHOWN_OVER_M }?.let { t("friends.map.accuracy", mapOf("meters" to it.roundToInt())) },
        location.battery?.let { NumberFormat.getPercentInstance().format(it) },
    ).joinToString(", ")
    val fill = (if (stale) colors.outline else colors.primary).toArgb()
    return LiveMark(
        id = position.friendHandle.lowercase(),
        at = drawn,
        plate = LivePlate.Friend(
            initials = nameInitials(position.displayName),
            fill = fill,
            ink = (if (stale) colors.surface else colors.onPrimary).toArgb(),
            avatar = avatar,
            dot = if (stale) null else colors.tertiary.toArgb(),
            dotRing = colors.surface.toArgb(),
        ),
        label = position.displayName,
        status = status,
        opacity = if (stale) 0.8f else 1f,
        pulse = if (stale) null else fill,
    )
}

/** Where the friend's plate is drawn this frame, gliding toward each new sample. */
@Composable
private fun rememberGlide(state: MapCanvasState, position: FriendPosition, reduceMotion: Boolean): Coordinates? {
    var drawn by remember { mutableStateOf<Coordinates?>(null) }
    var track by remember { mutableStateOf<MotionTrack?>(null) }
    val location = position.location
    LaunchedEffect(position.updatedAt) {
        val clock = System.currentTimeMillis().toDouble()
        val fresh = clock - location.timestamp <= MovementInterpolation.STALENESS_CAP_SEC * 1000
        val sample = MotionSample(location.coordinates, location.speed.takeIf { fresh }, location.heading.takeIf { fresh }, location.timestamp)
        val next = MovementInterpolation.buildTrack(drawn, track, sample, clock)
        track = next
        if (reduceMotion) {
            drawn = sample.position
            return@LaunchedEffect
        }
        while (true) {
            val at = drawn ?: sample.position
            val step = MarkerPace.step({ MovementInterpolation.predict(next, it) }, System.currentTimeMillis().toDouble(), drawn, state.metersPerPixel(at.lat) ?: 1.0)
            if (step.move) drawn = step.position
            val wait = step.nextMs ?: break
            delay(max(MIN_STEP_MS, wait.toLong()))
        }
    }
    return drawn
}

/** The friend's photo, square and software-backed so it can be drawn into the plate, or null until it loads. */
@Composable
private fun rememberAvatar(url: String?): Bitmap? {
    val context = LocalContext.current
    val px = with(LocalDensity.current) { PLATE_DP * density }.roundToInt()
    return produceState<Bitmap?>(null, url) {
        if (url == null) return@produceState
        val request = ImageRequest.Builder(context).data(url).size(px).allowHardware(false).build()
        value = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image?.toBitmap()
    }.value
}
