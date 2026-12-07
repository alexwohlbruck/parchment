package app.parchment.components.directions

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.layers.rememberTranslate
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.isCurrentLocation
import app.parchment.lib.directions.waypointLabel
import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.Waypoint
import kotlin.math.abs

private val ROW_HEIGHT = 48.dp
private val ROW_GAP = 8.dp
private val MARKER_SLOT = 24.dp

/**
 * The web's `WaypointInput` for two stops: From and To fields with a marker each, joined by a thin line, a `⋮` menu on each
 * (Current location when empty, Clear) and swap beside them. [onQuery] reports what's typed in the field being edited.
 */
@Composable
fun WaypointInput(
    waypoints: List<Waypoint>,
    editing: Int?,
    onEdit: (Int?) -> Unit,
    onQuery: (String) -> Unit,
    onCurrentLocation: (Int) -> Unit,
    onClear: (Int) -> Unit,
    onSwap: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val line = MaterialTheme.colorScheme.outlineVariant
    var turns by remember { mutableIntStateOf(0) }
    val rotation by animateFloatAsState(turns * 180f, label = "swap")
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(
            Modifier.weight(1f).drawBehind {
                val x = with(density) { (MARKER_SLOT / 2).toPx() }
                val top = with(density) { (ROW_HEIGHT / 2 + 12.dp).toPx() }
                val bottom = with(density) { (ROW_HEIGHT * 1.5f + ROW_GAP - 12.dp).toPx() }
                drawLine(line, Offset(x, top), Offset(x, bottom), strokeWidth = with(density) { 1.5.dp.toPx() })
            },
            verticalArrangement = Arrangement.spacedBy(ROW_GAP),
        ) {
            waypoints.take(2).forEachIndexed { index, waypoint ->
                StopRow(
                    index = index,
                    waypoint = waypoint,
                    editing = editing == index,
                    onEdit = onEdit,
                    onQuery = onQuery,
                    onCurrentLocation = { onCurrentLocation(index) },
                    onClear = { onClear(index) },
                    onReorder = {
                        turns++
                        onSwap()
                    },
                )
            }
        }
        val swap = rememberTranslate()("directions.swap", emptyMap())
        IconButton(
            onClick = {
                turns++
                onSwap()
            },
            modifier = Modifier.semantics { contentDescription = swap },
        ) {
            Box(Modifier.rotate(rotation)) { LucideIcon("ArrowUpDown", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

@Composable
private fun StopRow(
    index: Int,
    waypoint: Waypoint,
    editing: Boolean,
    onEdit: (Int?) -> Unit,
    onQuery: (String) -> Unit,
    onCurrentLocation: () -> Unit,
    onClear: () -> Unit,
    onReorder: () -> Unit,
) {
    val t = rememberTranslate()
    val label = waypointLabel(waypoint)
    val state = rememberTextFieldState(label)
    val focus = remember { FocusRequester() }
    val currentEditing by rememberUpdatedState(editing)
    val report by rememberUpdatedState(onQuery)
    LaunchedEffect(label, editing) {
        if (!editing && state.text.toString() != label) state.setTextAndPlaceCursorAtEnd(label)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { if (currentEditing) report(it) }
    }
    val chip = waypoint.isCurrentLocation
    Row(verticalAlignment = Alignment.CenterVertically) {
        StopMarker(waypoint, Modifier.reorderDrag(index, onReorder))
        Spacer(Modifier.width(12.dp))
        OutlinedTextField(
            state = state,
            modifier = Modifier
                .weight(1f)
                .height(ROW_HEIGHT)
                .focusRequester(focus)
                .onFocusChanged { if (it.isFocused) onEdit(index) else if (currentEditing) onEdit(null) },
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = MaterialTheme.typography.bodyLarge,
            contentPadding = PaddingValues(horizontal = 12.dp),
            placeholder = {
                if (chip) CurrentLocationChip(t("directions.currentLocation", emptyMap()))
                else Text(t(if (index == 0) "directions.from" else "directions.to", emptyMap()), maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingIcon = { StopMenu(empty = waypoint.point == null, onCurrentLocation = onCurrentLocation, onClear = onClear) },
        )
    }
}

/** Dragging a marker past the other row reorders the stops, which with two is a swap. */
private fun Modifier.reorderDrag(index: Int, onReorder: () -> Unit) = pointerInput(index) {
    var travelled = 0f
    val threshold = (ROW_HEIGHT / 2).toPx()
    detectVerticalDragGestures(
        onDragStart = { travelled = 0f },
        onDragEnd = { if (abs(travelled) > threshold && (travelled > 0) == (index == 0)) onReorder() },
    ) { _, dy -> travelled += dy }
}

/** The stop's place as a small solid icon in its category colour; a hollow ring for Current location or an empty stop. */
@Composable
private fun StopMarker(waypoint: Waypoint, modifier: Modifier = Modifier) {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val place = waypoint.place
    Box(modifier.size(MARKER_SLOT), contentAlignment = Alignment.Center) {
        if (place == null || waypoint.isCurrentLocation) {
            Box(
                Modifier
                    .size(16.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), CircleShape),
            )
        } else {
            ItemIcon(
                icon = getSearchResultIconName(place),
                iconPack = if (getSearchResultIconPack(place) == "maki") IconPack.Maki else IconPack.Lucide,
                customColor = palette.colorFor(getSearchResultCategory(place), LocalDarkTheme.current),
                size = ItemIconSize.Xs,
                variant = ItemIconVariant.Solid,
                shape = ItemIconShape.Circle,
            )
        }
    }
}

@Composable
private fun CurrentLocationChip(label: String) {
    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            LucideIcon("LocateFixed", 14.dp)
            Spacer(Modifier.width(4.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
private fun StopMenu(empty: Boolean, onCurrentLocation: () -> Unit, onClear: () -> Unit) {
    val t = rememberTranslate()
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more", emptyMap()))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (empty) DropdownMenuItem(
                text = { Text(t("directions.currentLocation", emptyMap())) },
                leadingIcon = { LucideIcon("LocateFixed", 20.dp) },
                onClick = {
                    open = false
                    onCurrentLocation()
                },
            )
            DropdownMenuItem(
                text = { Text(t("general.clear", emptyMap())) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null) },
                onClick = {
                    open = false
                    onClear()
                },
            )
        }
    }
}

