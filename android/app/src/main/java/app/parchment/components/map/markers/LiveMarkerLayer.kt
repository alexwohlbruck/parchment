package app.parchment.components.map.markers

import android.graphics.Bitmap
import android.graphics.PointF
import android.graphics.RectF
import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.ensureLayer
import app.parchment.components.map.setGeoJson
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.types.Coordinates
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression.get
import org.maplibre.android.style.expressions.Expression.has
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

// Friends, devices, trackers and notes as symbol layers, so they render in the same frame as the map under them.

/** Each set of live marks, bottom to top. */
enum class LiveFamily {
    Notes, Trackers, Devices, Friends;

    val source get() = "live-${name.lowercase()}"
    val layer get() = source
    val pulseLayer get() = "$source-pulse"
}

sealed interface LiveGlyph {
    data class Lucide(val name: String) : LiveGlyph
    data class Drawable(@param:DrawableRes val res: Int) : LiveGlyph
}

/** What a mark's image shows; equal plates share one style image. Sizes are in dp. */
sealed interface LivePlate {
    val size: Float
    val imageId: String

    /** A rounded square with the friend's photo or initials, and the live dot while they're sharing. */
    data class Friend(val initials: String, val fill: Int, val ink: Int, val avatar: Bitmap?, val dot: Int?, val dotRing: Int) : LivePlate {
        override val size get() = 28f
        override val imageId get() = "live-friend-$initials-$fill-$ink-${avatar?.let(System::identityHashCode)}-$dot-$dotRing"
    }

    /** A disc with a glyph; [resolved] adds the green check of a closed note. */
    data class Disc(
        override val size: Float,
        val fill: Int,
        val ink: Int,
        val ring: Int,
        val ringWidth: Float,
        val glyph: LiveGlyph,
        val glyphSize: Float,
        val resolved: Boolean = false,
    ) : LivePlate {
        override val imageId get() = "live-disc-$size-$fill-$ink-$ring-$ringWidth-$glyph-$glyphSize-$resolved"
    }
}

/** One mark: [pulse] is the colour of the ring it sends out while live. [label] and [status] are read by TalkBack. */
data class LiveMark(
    val id: String,
    val at: Coordinates,
    val plate: LivePlate,
    val label: String,
    val status: String? = null,
    val opacity: Float = 1f,
    val pulse: Int? = null,
)

private const val HIT_BOX_DP = 44f
private const val PULSE_LOOP_MS = 2_500L
private const val PULSE_GROW_SHARE = 0.7f
private const val PULSES = 3
private const val PULSE_FRAME_MS = 1000L / 30
private const val PULSE_ALPHA = 0.35f

/**
 * Draws [marks] as [family]'s layers and routes taps on them to [onTap] with the mark's id. Each change of [pulseKey]
 * sends three pulses from the marks that have one. Invisible nodes at rest carry each mark's semantics for TalkBack.
 */
@Composable
internal fun LiveMarks(state: MapCanvasState, family: LiveFamily, marks: List<LiveMark>, pulseKey: Any? = null, onTap: (String) -> Unit) {
    val context = LocalContext.current
    val renderer = remember(context) { LivePlateRenderer(context) }
    val tap by rememberUpdatedState(onTap)
    val style = state.loadedStyle?.style
    DisposableEffect(family) {
        state.liveMarkTaps[family] = { tap(it) }
        onDispose {
            state.liveMarkTaps.remove(family)
            state.liveMarks.remove(family)
        }
    }
    LaunchedEffect(family, marks) { state.liveMarks[family] = marks }
    DisposableEffect(style, family) {
        onDispose { if (style?.isFullyLoaded == true) style.clearLiveMarks(family) }
    }
    LaunchedEffect(style, marks) { style?.drawLiveMarks(family, marks, renderer) }
    val pulsing = marks.any { it.pulse != null }
    val reduceMotion = rememberReduceMotion()
    LaunchedEffect(style, pulseKey, pulsing, reduceMotion) {
        val layer = style?.getLayerAs<CircleLayer>(family.pulseLayer) ?: return@LaunchedEffect
        if (pulsing && !reduceMotion) pulse(layer)
        layer.setProperties(PropertyFactory.circleOpacity(0f))
    }
    LiveMarkSemantics(state, marks) { tap(it) }
}

private suspend fun pulse(layer: CircleLayer) {
    val start = withFrameMillis { it }
    while (true) {
        val elapsed = withFrameMillis { it } - start
        if (elapsed >= PULSES * PULSE_LOOP_MS) return
        val progress = ((elapsed % PULSE_LOOP_MS) / (PULSE_LOOP_MS * PULSE_GROW_SHARE)).coerceAtMost(1f)
        layer.setProperties(
            PropertyFactory.circleRadius(LIVE_PULSE_RADIUS * (0.9f + 0.9f * progress)),
            PropertyFactory.circleOpacity(PULSE_ALPHA * (1f - progress)),
        )
        delay(PULSE_FRAME_MS)
    }
}

/** The pulse disc is 1.6 × the 28 dp plate across. */
private const val LIVE_PULSE_RADIUS = 28f * 1.6f / 2

/** TalkBack's handle on each mark: sized like the plate, placed when the map rests, and never in the way of a touch. */
@Composable
private fun LiveMarkSemantics(state: MapCanvasState, marks: List<LiveMark>, onTap: (String) -> Unit) {
    if (state.isMoving) return
    marks.forEach { mark ->
        key(mark.id) {
            val size = mark.plate.size.dp
            Box(
                Modifier
                    .offset {
                        state.cameraIdles
                        val half = (size / 2).roundToPx()
                        val (x, y) = state.screenLocation(mark.at) ?: return@offset IntOffset(-10_000, -10_000)
                        IntOffset(x.roundToInt() - half, y.roundToInt() - half)
                    }
                    .size(size)
                    .semantics {
                        contentDescription = mark.label
                        mark.status?.let { stateDescription = it }
                        role = Role.Button
                        onClick {
                            onTap(mark.id)
                            true
                        }
                    },
            )
        }
    }
}

internal fun Style.drawLiveMarks(family: LiveFamily, marks: List<LiveMark>, renderer: LivePlateRenderer) {
    marks.map { it.plate }.distinct().forEach { if (getImage(it.imageId) == null) addImage(it.imageId, renderer.draw(it)) }
    setGeoJson(family.source, FeatureCollection.fromFeatures(marks.map { it.feature() }).toJson())
    val above = LiveFamily.entries.drop(family.ordinal + 1).map { it.pulseLayer }
    ensureLayer(
        CircleLayer(family.pulseLayer, family.source).withProperties(
            PropertyFactory.circleColor(get("pulse")),
            PropertyFactory.circleRadius(LIVE_PULSE_RADIUS),
            PropertyFactory.circleOpacity(0f),
            PropertyFactory.circlePitchAlignment("viewport"),
            PropertyFactory.circlePitchScale("viewport"),
        ).withFilter(has("pulse")),
        above,
    )
    ensureLayer(
        SymbolLayer(family.layer, family.source).withProperties(
            PropertyFactory.iconImage(get("image")),
            PropertyFactory.iconOpacity(get("opacity")),
            PropertyFactory.iconAllowOverlap(true),
            PropertyFactory.iconIgnorePlacement(true),
            PropertyFactory.iconPitchAlignment("viewport"),
            PropertyFactory.iconRotationAlignment("viewport"),
        ),
        above,
    )
}

internal fun Style.clearLiveMarks(family: LiveFamily) {
    removeLayer(family.layer)
    removeLayer(family.pulseLayer)
    removeSource(family.source)
}

/** The topmost live mark under [tap], as its family and id. */
internal fun MapLibreMap.liveMarkAt(tap: PointF, density: Float): Pair<LiveFamily, String>? {
    val style = style ?: return null
    val half = HIT_BOX_DP * density / 2
    val box = RectF(tap.x - half, tap.y - half, tap.x + half, tap.y + half)
    return LiveFamily.entries.reversed().filter { style.getLayer(it.layer) != null }.firstNotNullOfOrNull { family ->
        queryRenderedFeatures(box, family.layer).firstOrNull()?.takeIf { it.hasNonNullValueForProperty("id") }?.let { family to it.getStringProperty("id") }
    }
}

private fun LiveMark.feature() = Feature.fromGeometry(Point.fromLngLat(at.lng, at.lat)).apply {
    addStringProperty("id", id)
    addStringProperty("image", plate.imageId)
    addNumberProperty("opacity", opacity)
    pulse?.let { addStringProperty("pulse", "#%06X".format(it and 0xFFFFFF)) }
}
