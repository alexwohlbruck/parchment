package app.parchment.components.map.markers

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import coil3.compose.AsyncImage
import java.text.NumberFormat
import java.time.Instant
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val PLATE = 28.dp
private val DOT = 10.dp
private const val MIN_STEP_MS = 16L
private const val ACCURACY_SHOWN_OVER_M = 30.0

/**
 * The web's friend-locations-layer.ts as views over the map: one live plate per friend sharing with the user while the
 * Friends layer is on. A plate follows the camera by layout alone; its coordinate changes only when a new sample
 * arrives, gliding there and dead-reckoning briefly while it has drifted half a pixel, then sleeping.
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
    positions.values.forEach { position ->
        key(position.friendHandle.lowercase()) {
            FriendMarker(state, position, tick, reduceMotion) { navigator.navigate(Route.FriendDetail(position.friendHandle)) }
        }
    }
}

@Composable
private fun FriendMarker(state: MapCanvasState, position: FriendPosition, now: Long, reduceMotion: Boolean, onTap: () -> Unit) {
    val density = LocalDensity.current
    val translate = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    var drawn by remember { mutableStateOf<Coordinates?>(null) }
    var track by remember { mutableStateOf<MotionTrack?>(null) }
    val stale = position.isStale(now)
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

    val half = with(density) { (PLATE / 2).roundToPx() }
    val ago = formatTimeAgo(Instant.ofEpochMilli(position.updatedAt), translate, Instant.ofEpochMilli(now))
    val status = listOfNotNull(
        "${t(if (stale) "general.lastSeen" else "general.updated")} $ago",
        location.accuracy?.takeIf { it > ACCURACY_SHOWN_OVER_M }?.let { t("friends.map.accuracy", mapOf("meters" to it.roundToInt())) },
        location.battery?.let { NumberFormat.getPercentInstance().format(it) },
    ).joinToString(", ")
    val plateColor = if (stale) colors.outline else colors.primary
    val ink = if (stale) colors.surface else colors.onPrimary
    Box(
        Modifier
            .offset {
                state.cameraMoves
                val point = drawn?.let(state::screenLocation) ?: return@offset IntOffset(-10_000, -10_000)
                IntOffset(point.first.roundToInt() - half, point.second.roundToInt() - half)
            }
            .size(PLATE)
            .graphicsLayer { alpha = if (stale) 0.8f else 1f }
            .semantics {
                contentDescription = position.displayName
                stateDescription = status
            }
            .clickable(role = Role.Button, onClick = onTap),
        contentAlignment = Alignment.Center,
    ) {
        if (!stale && !reduceMotion) LivePulse(plateColor, PLATE)
        Box(
            Modifier.size(PLATE).shadow(3.dp, RoundedCornerShape(8.dp)).clip(RoundedCornerShape(8.dp)).background(plateColor).border(2.dp, Color.White, RoundedCornerShape(8.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(nameInitials(position.displayName), color = ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            position.friendPicture?.let { picture ->
                AsyncImage(model = picture, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(PLATE))
            }
        }
        if (!stale) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(3.dp, 3.dp).size(DOT).background(colors.tertiary, CircleShape).border(1.5.dp, colors.surface, CircleShape),
            )
        }
    }
}
