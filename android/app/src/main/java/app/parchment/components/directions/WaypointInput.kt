package app.parchment.components.directions

import androidx.compose.ui.res.stringResource
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.ConstraintSummary
import app.parchment.lib.directions.LegPlan
import app.parchment.lib.directions.LegStatus
import app.parchment.lib.directions.SummaryTone
import app.parchment.lib.directions.isCurrentLocation
import app.parchment.lib.directions.waypointLabel
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.search.getSearchResultCategory
import app.parchment.lib.search.getSearchResultIconName
import app.parchment.lib.search.getSearchResultIconPack
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.Waypoint
import kotlin.math.roundToInt

private val ROW_HEIGHT = 48.dp
private val ROW_GAP = 8.dp
private val LEG_ROW_HEIGHT = 32.dp
private val MARKER_SLOT = 24.dp
private val FIELD_CORNER = 12.dp

/** A leg row under a stop: the leg's chosen option or its status, and whether it's the one listed. */
data class LegRow(val index: Int, val plan: LegPlan, val active: Boolean, val times: String?)

/** What a stop's field can do; [onMove] reorders by dragging a marker. */
class WaypointActions(
    val onEdit: (Int?) -> Unit,
    val onQuery: (String) -> Unit,
    val onCurrentLocation: (Int) -> Unit,
    val onClear: (Int) -> Unit,
    val onSwap: () -> Unit,
    val onMove: (from: Int, to: Int) -> Unit,
    val onTime: (Int) -> Unit,
    val onLeg: (Int) -> Unit,
    val onAddStop: () -> Unit,
)

/**
 * The web's `WaypointInput`: a field per stop with its marker on one line, a `⋮` menu on each (Current location when
 * empty, a time, Clear or Remove), swap beside two stops, a leg row under each stop planned leg by leg, and Add stop.
 */
@Composable
fun WaypointInput(
    waypoints: List<Waypoint>,
    editing: Int?,
    summaries: List<ConstraintSummary?>,
    legs: Map<Int, LegRow>,
    actions: WaypointActions,
    modifier: Modifier = Modifier,
) {
    val t = rememberTranslate()
    var turns by remember { mutableIntStateOf(0) }
    val rotation by animateFloatAsState(turns * 180f, label = "swap")
    val pair = waypoints.size == 2
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = if (pair) 4.dp else 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
                waypoints.forEachIndexed { index, waypoint ->
                    Column {
                        StopRow(
                            index = index,
                            count = waypoints.size,
                            waypoint = waypoint,
                            editing = editing == index,
                            summary = summaries.getOrNull(index),
                            joined = legs[index] != null,
                            actions = actions,
                            onReorder = { to ->
                                if (pair) turns++
                                actions.onMove(index, to)
                            },
                        )
                        legs[index]?.let { LegRowView(it, last = index == waypoints.lastIndex) { actions.onLeg(it.index) } }
                    }
                }
            }
            if (pair) {
                val swap = t("directions.swap")
                IconButton(
                    onClick = {
                        turns++
                        actions.onSwap()
                    },
                    modifier = Modifier.semantics { contentDescription = swap },
                ) {
                    Box(Modifier.rotate(rotation)) { LucideIcon("ArrowUpDown", 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
        AddStopRow(actions.onAddStop)
    }
}

@Composable
private fun StopRow(
    index: Int,
    count: Int,
    waypoint: Waypoint,
    editing: Boolean,
    summary: ConstraintSummary?,
    joined: Boolean,
    actions: WaypointActions,
    onReorder: (Int) -> Unit,
) {
    val t = rememberTranslate()
    val label = waypointLabel(waypoint)
    val state = rememberTextFieldState(label)
    val focus = remember { FocusRequester() }
    val currentEditing by rememberUpdatedState(editing)
    val report by rememberUpdatedState(actions.onQuery)
    LaunchedEffect(label, editing) {
        if (!editing && state.text.toString() != label) state.setTextAndPlaceCursorAtEnd(label)
    }
    LaunchedEffect(editing) { if (editing) runCatching { focus.requestFocus() } }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { if (currentEditing) report(it) }
    }
    var drag by remember { mutableFloatStateOf(0f) }
    val fieldName = t(if (index == 0) "directions.from" else "directions.to")
    val moveUp = stringResource(R.string.general__moveUp)
    val moveDown = stringResource(R.string.general__moveDown)
    val chip = waypoint.isCurrentLocation
    val shape = if (joined) RoundedCornerShape(topStart = FIELD_CORNER, topEnd = FIELD_CORNER) else RoundedCornerShape(FIELD_CORNER)
    val fieldColor = MaterialTheme.colorScheme.surfaceContainerHigh
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.graphicsLayer { translationY = drag }) {
        StopMarker(
            waypoint,
            top = index > 0,
            bottom = index < count - 1,
            joined = joined,
            modifier = Modifier.reorderDrag(index, count, onDrag = { drag = it }, onReorder = onReorder),
        )
        Spacer(Modifier.width(12.dp))
        TextField(
            state = state,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = ROW_HEIGHT)
                .focusRequester(focus)
                .semantics {
                    if (state.text.isEmpty()) contentDescription = fieldName
                    customActions = listOfNotNull(
                        CustomAccessibilityAction(moveUp) { onReorder(index - 1); true }.takeIf { index > 0 },
                        CustomAccessibilityAction(moveDown) { onReorder(index + 1); true }.takeIf { index < count - 1 },
                    )
                }
                .onFocusChanged { if (it.isFocused) actions.onEdit(index) else if (currentEditing) actions.onEdit(null) },
            lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = MaterialTheme.typography.bodyLarge,
            shape = shape,
            colors = TextFieldDefaults.colors(
                focusedContainerColor = fieldColor,
                unfocusedContainerColor = fieldColor,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
            contentPadding = PaddingValues(horizontal = 12.dp),
            placeholder = {
                if (chip) CurrentLocationChip(t("directions.currentLocation"))
                else Text(t(if (index == 0) "directions.from" else "directions.to"), maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    summary?.takeIf { !editing }?.let { TimeBadge(it) }
                    StopMenu(
                        empty = waypoint.point == null,
                        timed = summary?.tone == SummaryTone.Set,
                        removes = count > 2,
                        onCurrentLocation = { actions.onCurrentLocation(index) },
                        onTime = { actions.onTime(index) },
                        onClear = { actions.onClear(index) },
                    )
                }
            },
        )
    }
}

@Composable
private fun TimeBadge(summary: ConstraintSummary) {
    val set = summary.tone == SummaryTone.Set
    Text(
        summary.text,
        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
        color = if (set) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

/** Long-press a marker and drag it past other rows to move the stop there. */
private fun Modifier.reorderDrag(index: Int, count: Int, onDrag: (Float) -> Unit, onReorder: (Int) -> Unit) = pointerInput(index, count) {
    val pitch = (ROW_HEIGHT + ROW_GAP).toPx()
    var travelled = 0f
    detectDragGesturesAfterLongPress(
        onDragStart = { travelled = 0f },
        onDragEnd = {
            val to = (index + (travelled / pitch).roundToInt()).coerceIn(0, count - 1)
            onDrag(0f)
            if (to != index) onReorder(to)
        },
        onDragCancel = { onDrag(0f) },
    ) { change, amount ->
        change.consume()
        travelled += amount.y
        onDrag(travelled)
    }
}

/** The leg into a stop, joined to its field: the chosen option's chips and times, or where planning stands. */
@Composable
private fun LegRowView(row: LegRow, last: Boolean, onClick: () -> Unit) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val pick = row.plan.pick
    val bar = colors.primary
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(MARKER_SLOT).height(LEG_ROW_HEIGHT).connector(!last, colors.outlineVariant))
        Spacer(Modifier.width(12.dp))
        Row(
            Modifier
                .weight(1f)
                .height(LEG_ROW_HEIGHT)
                .background(if (row.active) colors.secondaryContainer else colors.surfaceContainerHigh, RoundedCornerShape(bottomStart = FIELD_CORNER, bottomEnd = FIELD_CORNER))
                .drawBehind { if (row.active) drawRect(bar, size = size.copy(width = 2.dp.toPx())) }
                .clickable(onClick = onClick)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val status = when (row.plan.status) {
                LegStatus.Waiting -> t("directions.legs.whenReady")
                LegStatus.Failed -> t("directions.noTrips")
                LegStatus.Loading, LegStatus.Pending -> t("directions.legs.planning")
                LegStatus.Ready -> null
            }
            if (pick != null) {
                TripLegChips(pick, Modifier.weight(1f))
                row.times?.let { Text(it, style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant, maxLines = 1) }
            } else {
                Text(
                    status.orEmpty(),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (row.active) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun AddStopRow(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .height(ROW_HEIGHT)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(MARKER_SLOT), contentAlignment = Alignment.Center) { LucideIcon("Plus", 20.dp, tint = colors.primary) }
        Spacer(Modifier.width(12.dp))
        Text(rememberTranslate()("directions.addStop"), style = MaterialTheme.typography.labelLarge, color = colors.primary)
    }
}

/** The line joining the markers through a leg row, on to the next stop's gap. */
private fun Modifier.connector(shown: Boolean, color: Color) = drawBehind {
    if (!shown) return@drawBehind
    val x = size.width / 2
    drawLine(color, Offset(x, 0f), Offset(x, size.height + ROW_GAP.toPx()), 1.5.dp.toPx())
}

/** The stop's place as a small solid icon in its category colour; a hollow ring for Current location or an empty stop. */
@Composable
private fun StopMarker(waypoint: Waypoint, top: Boolean, bottom: Boolean, joined: Boolean, modifier: Modifier = Modifier) {
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val place = waypoint.place
    val line = MaterialTheme.colorScheme.outlineVariant
    Box(
        modifier
            .width(MARKER_SLOT)
            .height(ROW_HEIGHT)
            .drawBehind {
                val x = size.width / 2
                val stroke = 1.5.dp.toPx()
                val gap = 12.dp.toPx()
                val mid = size.height / 2
                if (top) drawLine(line, Offset(x, -ROW_GAP.toPx()), Offset(x, mid - gap), stroke)
                if (bottom) drawLine(line, Offset(x, mid + gap), Offset(x, size.height + if (joined) 0f else ROW_GAP.toPx()), stroke)
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(contentAlignment = Alignment.Center) {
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
private fun StopMenu(empty: Boolean, timed: Boolean, removes: Boolean, onCurrentLocation: () -> Unit, onTime: () -> Unit, onClear: () -> Unit) {
    val t = rememberTranslate()
    var open by remember { mutableStateOf(false) }
    fun pick(action: () -> Unit) {
        open = false
        action()
    }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more"))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (empty) DropdownMenuItem(
                text = { Text(t("directions.currentLocation")) },
                leadingIcon = { LucideIcon("LocateFixed", 20.dp) },
                onClick = { pick(onCurrentLocation) },
            )
            else DropdownMenuItem(
                text = { Text(t(if (timed) "directions.waypointTime.editTime" else "directions.waypointTime.setTime")) },
                leadingIcon = { LucideIcon("Clock", 20.dp) },
                onClick = { pick(onTime) },
            )
            DropdownMenuItem(
                text = { Text(t(if (removes) "general.remove" else "general.clear")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_close), contentDescription = null) },
                onClick = { pick(onClear) },
            )
        }
    }
}

/** The stops folded into one row while the sheet rests below full height, so the trips show above the map. */
@Composable
fun WaypointSummary(waypoints: List<Waypoint>, onExpand: () -> Unit, onSwap: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    fun label(waypoint: Waypoint) = waypointLabel(waypoint).ifEmpty { t("directions.currentLocation") }
    val origin = waypoints.first()
    val destination = waypoints.last()
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        StopMarker(destination, top = false, bottom = false, joined = false)
        Spacer(Modifier.width(12.dp))
        Row(
            Modifier
                .weight(1f)
                .heightIn(min = ROW_HEIGHT)
                .clip(RoundedCornerShape(FIELD_CORNER))
                .background(colors.surfaceContainerHigh)
                .clickable(onClickLabel = t("general.edit"), onClick = onExpand)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(label(destination), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    t("directions.fromPlace", mapOf("place" to label(origin))),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        val swap = t("directions.swap")
        IconButton(onClick = onSwap, modifier = Modifier.semantics { contentDescription = swap }) {
            LucideIcon("ArrowUpDown", 20.dp, tint = colors.onSurfaceVariant)
        }
    }
}
