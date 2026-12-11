package app.parchment.components.map.markers

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.map.PIN_IMAGE
import app.parchment.components.map.PIN_TIP_OFFSET
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.t
import app.parchment.lib.layers.NOTES_LAYER
import app.parchment.lib.layers.isLayerVisible
import app.parchment.lib.notes.NoteTiles
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.OsmNote
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlin.math.roundToInt

private val DISC = 22.dp
private const val SETTLE_MS = 250L

/**
 * `notes-layer.service.ts` as views over the map: one disc per OSM note in view while the OSM Notes layer is on, fetched a
 * tile at a time as the camera settles. Tapping one opens the note.
 */
@Composable
fun NoteMarkers(state: MapCanvasState) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val cache by container.notesStore.cache.collectAsStateWithLifecycle()
    val visible = container.osmAccount.fixture != null || library.isLayerVisible(NOTES_LAYER)
    var bbox by remember { mutableStateOf<NoteTiles.Bbox?>(null) }
    LaunchedEffect(visible) {
        if (!visible) return@LaunchedEffect
        snapshotFlow { state.isMoving to state.cameraMoves }
            .filter { !it.first }
            .debounce(SETTLE_MS)
            .distinctUntilChanged()
            .collect {
                val bounds = state.visibleBounds() ?: return@collect
                val box = NoteTiles.Bbox(bounds.west, bounds.south, bounds.east, bounds.north)
                bbox = box
                container.notesService.notesIn(box)
            }
    }
    if (!visible) return
    val box = bbox ?: return
    if (box.area > NoteTiles.MAX_AREA) return
    cache.notesIn(box).forEach { note ->
        key(note.id) { NoteMarker(state, note) { navigator.navigate(Route.Note(note.id.toString())) } }
    }
}

@Composable
private fun NoteMarker(state: MapCanvasState, note: OsmNote, onTap: () -> Unit) {
    val half = with(LocalDensity.current) { (DISC / 2).roundToPx() }
    val ring = if (isSystemInDarkTheme()) Color(0xFF0C0C0C) else Color.White
    val label = t("notes.noteTitle", mapOf("id" to note.id.toString()))
    val status = t(if (note.isOpen) "notes.open" else "notes.closed")
    Box(
        Modifier
            .offset {
                state.cameraMoves
                val screen = state.screenLocation(app.parchment.types.Coordinates(note.lat, note.lng)) ?: return@offset IntOffset(-10_000, -10_000)
                IntOffset(screen.first.roundToInt() - half, screen.second.roundToInt() - half)
            }
            .size(DISC)
            .semantics {
                contentDescription = label
                stateDescription = status
            }
            .clickable(role = Role.Button, onClick = onTap),
    ) {
        NoteDisc(DISC, ring)
        if (!note.isOpen) NoteResolvedBadge(Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp), ring)
    }
}

/** The primary disc with a speech bubble that marks a note on the map and heads its page. */
@Composable
fun NoteDisc(size: androidx.compose.ui.unit.Dp, ring: Color? = null) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(size)
            .then(if (ring != null) Modifier.shadow(3.dp, CircleShape).border(1.5.dp, ring, CircleShape) else Modifier)
            .background(colors.primary, CircleShape),
        contentAlignment = Alignment.Center,
    ) { LucideIcon("MessageSquare", size * 0.55f, tint = colors.onPrimary) }
}

/** The green check on a resolved note. */
@Composable
fun NoteResolvedBadge(modifier: Modifier = Modifier, ring: Color = MaterialTheme.colorScheme.surface) {
    Icon(
        painterResource(R.drawable.ic_check_circle),
        contentDescription = null,
        tint = Color(0xFF16A34A),
        modifier = modifier.size(12.dp).background(ring, CircleShape),
    )
}

/**
 * `CentrePinStore`'s pin: the selected-place teardrop fixed at the centre of the map above the sheet, with the point
 * under its tip reported back as the camera settles.
 */
@Composable
fun CentrePin(state: MapCanvasState) {
    val store = LocalAppContainer.current.centrePinStore
    val pin by store.pin.collectAsStateWithLifecycle()
    if (pin == null) return
    LaunchedEffect(pin?.owner) {
        snapshotFlow { state.cameraMoves }.collect { state.visibleCenter()?.first?.let(store::moved) }
    }
    val image = remember(state.loadedStyle, state.isMoving) { state.loadedStyle?.style?.getImage(PIN_IMAGE)?.asImageBitmap() }
    val density = LocalDensity.current
    if (image == null) return FallbackPin(state)
    Box(
        Modifier
            .offset {
                state.cameraMoves
                val (_, screen) = state.visibleCenter() ?: return@offset IntOffset(-10_000, -10_000)
                IntOffset((screen.x - image.width / 2f).roundToInt(), (screen.y - image.height + PIN_TIP_OFFSET * density.density).roundToInt())
            }
            .wrapContentSize(unbounded = true)
            .requiredSize(with(density) { image.width.toDp() }, with(density) { image.height.toDp() }),
    ) { Image(image, contentDescription = null) }
}

/** The pin as a symbol, for a style without the selected-place image. */
@Composable
private fun FallbackPin(state: MapCanvasState) {
    val size = 40.dp
    val half = with(LocalDensity.current) { (size / 2).roundToPx() }
    val tall = with(LocalDensity.current) { size.roundToPx() }
    Icon(
        painterResource(R.drawable.ic_location_on),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .offset {
                state.cameraMoves
                val (_, screen) = state.visibleCenter() ?: return@offset IntOffset(-10_000, -10_000)
                IntOffset(screen.x.roundToInt() - half, screen.y.roundToInt() - tall)
            }
            .size(size),
    )
}
