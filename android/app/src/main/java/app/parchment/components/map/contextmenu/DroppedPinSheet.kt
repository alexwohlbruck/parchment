package app.parchment.components.map.contextmenu

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.place.card.PlaceCategoryIcon
import app.parchment.components.sheet.BottomSheet
import app.parchment.components.sheet.SheetDetent
import app.parchment.components.sheet.BottomSheetState
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.TextPlaceholder
import app.parchment.lib.map.ContextMenuItem
import app.parchment.lib.map.coordinatesLabel
import app.parchment.stores.map.MapContextMenu
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private const val MAX_HEIGHT_RATIO = 0.7f
private val BACK_SLIDE = 48.dp

/**
 * Google Maps' dropped-pin sheet: a non-modal sheet over the content sheet with the spot as its title, the directions
 * actions as buttons, then the coordinates and the submenus as rows. Swiping it away, back or a map tap closes it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DroppedPinSheet(
    state: BottomSheetState,
    menu: MapContextMenu?,
    sections: List<List<ContextMenuItem>>?,
    actions: ContextMenuActions,
    onDismiss: () -> Unit,
) {
    val last = remember { object { var menu: MapContextMenu? = null; var sections: List<List<ContextMenuItem>> = emptyList() } }
    if (menu != null && sections != null) {
        last.menu = menu
        last.sections = sections
    }
    val open = menu != null
    val isOpen by rememberUpdatedState(open)
    LaunchedEffect(open) { state.animateTo(if (open) SheetDetent.Peek else SheetDetent.Hidden) }
    LaunchedEffect(state) {
        var previous = state.detent
        snapshotFlow { state.detent }.collect { detent ->
            if (detent == SheetDetent.Hidden && previous != SheetDetent.Hidden && isOpen) onDismiss()
            previous = detent
        }
    }
    val scope = rememberCoroutineScope()
    val backProgress = remember { Animatable(0f) }
    PredictiveBackHandler(enabled = open) { events ->
        try {
            events.collect { backProgress.snapTo(it.progress) }
            onDismiss()
            backProgress.snapTo(0f)
        } catch (e: CancellationException) {
            scope.launch { backProgress.animateTo(0f) }
            throw e
        }
    }
    val visible by remember { derivedStateOf { isOpen || state.top < state.offsets.hidden - 1f } }
    val shown = last.menu ?: return
    if (!visible) return

    val density = LocalDensity.current
    var peek by remember { mutableStateOf(152.dp) }
    val (spot, act, rest) = last.sections
    val head = spot.first()
    BottomSheet(
        state = state,
        peekHeight = peek,
        halfRatio = null,
        fullRatio = MAX_HEIGHT_RATIO,
        hideable = true,
        protectNavigationBar = true,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer { translationY = backProgress.value * BACK_SLIDE.toPx() },
    ) {
        Column(Modifier.onSizeChanged { peek = with(density) { it.height.toDp() } }) {
            BottomSheetDefaults.DragHandle(Modifier.align(Alignment.CenterHorizontally))
            Title(head, shown, actions)
            ActionButtons(act, actions)
            Spacer(Modifier.height(8.dp))
        }
        HorizontalDivider()
        Column(Modifier.verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            spot.filterIsInstance<ContextMenuItem.OpenCoords>().takeIf { head !is ContextMenuItem.OpenCoords }?.forEach { coords ->
                CompactListRow(
                    headline = { Text(coords.label) },
                    leading = { SymbolIcon(R.drawable.ic_my_location) },
                    onClick = { actions.run(coords) },
                )
            }
            (act + rest).forEach { SubmenuRow(it, actions) }
        }
    }
}

/** The place's name or address, opening it; a placeholder while geocoding; the coordinates when there's nothing else. */
@Composable
private fun Title(head: ContextMenuItem, menu: MapContextMenu, actions: ContextMenuActions) {
    val loading = stringResource(R.string.map__contextMenu__loadingAddress)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(if (head is ContextMenuItem.OpenPlace) Modifier.clickable(role = Role.Button) { actions.run(head) } else Modifier)
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) {
                heading()
                liveRegion = LiveRegionMode.Polite
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            if (head is ContextMenuItem.OpenPlace && head.place != null) PlaceCategoryIcon(head.place)
            else Icon(painterResource(R.drawable.ic_location_on), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.width(12.dp))
        val style = MaterialTheme.typography.titleLarge
        when (head) {
            is ContextMenuItem.OpenPlace -> Text(head.label, style = style, maxLines = 2, overflow = TextOverflow.Ellipsis)
            ContextMenuItem.Loading -> ProvideTextStyle(style) {
                TextPlaceholder(200.dp, Modifier.semantics { contentDescription = loading })
            }
            else -> Text(coordinatesLabel(menu.spot.point), style = style)
        }
    }
}

/** Directions here filled and Plan route from here tonal, or Add stop alone, in a scrolling row as Google Maps' chips. */
@Composable
private fun ActionButtons(items: List<ContextMenuItem>, actions: ContextMenuActions) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items.sortedBy { it != ContextMenuItem.DirectionsTo }.forEach { item ->
            val (label, icon) = actionOf(item) ?: return@forEach
            val content: @Composable () -> Unit = {
                Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(label))
            }
            if (item == ContextMenuItem.DirectionsFrom) {
                FilledTonalButton(onClick = { actions.run(item) }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) { content() }
            } else {
                Button(onClick = { actions.run(item) }, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) { content() }
            }
        }
    }
}

/** A row that opens its submenu as a dropdown anchored to it. */
@Composable
private fun SubmenuRow(item: ContextMenuItem, actions: ContextMenuActions) {
    val (label, icon) = submenuOf(item) ?: return
    var expanded by remember { mutableStateOf(false) }
    Box {
        CompactListRow(
            headline = { Text(stringResource(label)) },
            leading = { SymbolIcon(icon) },
            onClick = { expanded = true },
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }, offset = DpOffset(56.dp, 0.dp)) {
            SubmenuItems(item, actions)
        }
    }
}
