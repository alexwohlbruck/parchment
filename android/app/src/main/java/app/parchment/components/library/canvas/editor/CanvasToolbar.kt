package app.parchment.components.library.canvas.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.library.collections.IconChoice
import app.parchment.components.library.collections.IconPicker
import app.parchment.components.map.themeColorHex
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.GroupOption
import app.parchment.lib.canvas.TOOL_AUTOCOMPLETES
import app.parchment.lib.canvas.TOOL_STYLE_OPTIONS
import app.parchment.lib.canvas.hasStyleOption
import app.parchment.lib.isochrone.CONTOUR_MINUTE_STEP
import app.parchment.lib.isochrone.MIN_CONTOUR_MINUTES
import app.parchment.lib.isochrone.maxMinutesForMode
import app.parchment.types.IsochroneMode
import kotlinx.serialization.json.JsonPrimitive

/** The slots of the tool bar, each one tool or a group behind one button. */
internal val TOOL_SLOTS = listOf(
    listOf("pin"), listOf("line", "route"), listOf("polygon", "rectangle", "circle", "isochrone"),
    listOf("doodle"), listOf("text", "note"), listOf("erase"),
)

private val ISOCHRONE_GLYPHS = mapOf(IsochroneMode.Walk to "Footprints", IsochroneMode.Bike to "Bike", IsochroneMode.Car to "CarFront", IsochroneMode.Transit to "TrainFront")
private val ISOCHRONE_LABELS = mapOf(IsochroneMode.Walk to "isochrone.modeWalk", IsochroneMode.Bike to "isochrone.modeBike", IsochroneMode.Car to "isochrone.modeCar", IsochroneMode.Transit to "isochrone.modeTransit")

/** Where new marks go: the canvas or a group, as the destination picker lists them. */
class DestinationChoice(val groups: List<GroupOption>, val selected: String?, val choose: (String?) -> Unit)

/**
 * The floating tool bar above the sheet: the hint, the armed tool's options, then the tools with Undo and Redo or Done.
 * Grouped slots remember the last tool used and open their menu on a second tap or a long press.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CanvasToolbar(tools: CanvasTools, model: CanvasEditorModel, destination: DestinationChoice, modifier: Modifier = Modifier) {
    val armed = model.drawing.tool
    model.historyVersion
    var styling by remember { mutableStateOf(false) }
    val narrow = LocalConfiguration.current.screenWidthDp < 360
    Column(modifier.widthIn(max = 560.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val hint = armed?.takeIf { it !in setOf("pin", "erase") && model.drawing.positions.isEmpty() && tools.stroke.isEmpty() }
        if (hint != null) {
            Surface(
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            ) {
                Text(t("canvases.toolbar.tapHints.$hint"), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
            }
        }
        AnimatedVisibility(
            visible = armed != null && TOOL_STYLE_OPTIONS[armed].orEmpty().isNotEmpty(),
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
        ) {
            armed?.let { ToolOptions(tools, model, it, destination) { styling = true } }
        }
        HorizontalFloatingToolbar(
            expanded = true,
            modifier = if (narrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier,
        ) {
            SelectButton(selected = armed == null, onSelect = tools::disarm)
            TOOL_SLOTS.forEachIndexed { index, slot ->
                val tool = if (armed != null && armed in slot) armed else tools.slotTool(index)
                ToolButton(tools, slot, tool, selected = armed == tool)
            }
            IconButton(onClick = tools::undo, enabled = model.history.canUndo) {
                Icon(painterResource(R.drawable.ic_undo), contentDescription = t("canvases.toolbar.undoEdit"))
            }
            if (tools.drawingInProgress && armed !in TOOL_AUTOCOMPLETES && armed != "isochrone") {
                FilledIconButton(onClick = tools::finish, enabled = tools.canFinish) {
                    Icon(painterResource(R.drawable.ic_check), contentDescription = t("general.done"))
                }
            } else {
                IconButton(onClick = tools::redo, enabled = model.history.canRedo) {
                    Icon(painterResource(R.drawable.ic_redo), contentDescription = t("canvases.toolbar.redoEdit"))
                }
            }
        }
    }
    if (styling && armed != null) StyleSheet(armed, model) { styling = false }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ToolOptions(tools: CanvasTools, model: CanvasEditorModel, tool: String, destination: DestinationChoice, openStyle: () -> Unit) {
    val style = model.styles[tool].orEmpty()
    HorizontalFloatingToolbar(
        expanded = true,
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors(),
        modifier = Modifier.padding(bottom = 8.dp),
    ) {
        val color = cssColor(themeColorHex(styleColor(tool) { style[it] }))
        val colorLabel = t("canvases.annotations.color")
        IconButton(onClick = openStyle, modifier = Modifier.semantics { contentDescription = colorLabel }) {
            Box(Modifier.size(22.dp).background(color, CircleShape).border(2.dp, MaterialTheme.colorScheme.surface, CircleShape))
        }
        if (tool == "route") listOf("walking", "cycling", "driving").forEach { mode ->
            val label = t("directions.modes.$mode")
            IconToggleButton(
                checked = tools.routeMode == mode,
                onCheckedChange = { tools.chooseRouteMode(mode) },
                modifier = Modifier.semantics { contentDescription = label },
            ) { LucideIcon(ROUTE_MODE_GLYPHS.getValue(mode), 20.dp, tint = LocalContentColor.current) }
        }
        if (tool == "isochrone") ReachOptions(tools)
        val more = t("canvases.dataSettings.more")
        if (TOOL_STYLE_OPTIONS[tool].orEmpty().any { it != "color" }) IconButton(onClick = openStyle, modifier = Modifier.semantics { contentDescription = more }) {
            LucideIcon("SlidersHorizontal", 20.dp, tint = LocalContentColor.current)
        }
        if (destination.groups.isNotEmpty() && !tools.drawingInProgress) DestinationButton(destination)
        if (tools.pending) Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp) }
    }
}

@Composable
private fun ReachOptions(tools: CanvasTools) {
    var modes by remember { mutableStateOf(false) }
    var minutes by remember { mutableStateOf(false) }
    Box {
        val label = t(ISOCHRONE_LABELS.getValue(tools.isochroneMode))
        IconButton(onClick = { modes = true }, modifier = Modifier.semantics { contentDescription = label }) {
            LucideIcon(ISOCHRONE_GLYPHS.getValue(tools.isochroneMode), 20.dp, tint = LocalContentColor.current)
        }
        DropdownMenu(expanded = modes, onDismissRequest = { modes = false }) {
            IsochroneMode.entries.forEach { mode ->
                DropdownMenuItem(
                    text = { Text(t(ISOCHRONE_LABELS.getValue(mode))) },
                    leadingIcon = { LucideIcon(ISOCHRONE_GLYPHS.getValue(mode), 20.dp, tint = LocalContentColor.current) },
                    trailingIcon = if (mode == tools.isochroneMode) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null) }) else null,
                    onClick = { modes = false; tools.setReach(mode, tools.isochroneMinutes) },
                )
            }
        }
    }
    Box {
        TextButton(onClick = { minutes = true }) { Text(t("isochrone.minutes", count = tools.isochroneMinutes)) }
        DropdownMenu(expanded = minutes, onDismissRequest = { minutes = false }, modifier = Modifier.heightIn(max = 320.dp)) {
            (MIN_CONTOUR_MINUTES..maxMinutesForMode(tools.isochroneMode) step CONTOUR_MINUTE_STEP).forEach { value ->
                DropdownMenuItem(
                    text = { Text(t("isochrone.minutes", count = value)) },
                    trailingIcon = if (value == tools.isochroneMinutes) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null) }) else null,
                    onClick = { minutes = false; tools.setReach(tools.isochroneMode, value) },
                )
            }
        }
    }
}

@Composable
private fun DestinationButton(destination: DestinationChoice) {
    var open by remember { mutableStateOf(false) }
    val title = t("canvases.groups.destination")
    val name = destination.groups.firstOrNull { it.id == destination.selected }?.name ?: t("canvases.groups.canvas")
    Box {
        TextButton(onClick = { open = true }, modifier = Modifier.semantics { stateDescription = name; contentDescription = title }) {
            LucideIcon(if (destination.selected == null) "Layers" else "Folder", 18.dp, tint = LocalContentColor.current)
            Text(name, maxLines = 1, modifier = Modifier.padding(start = 6.dp).widthIn(max = 120.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            DropdownMenuItem(
                text = { Text(t("canvases.groups.canvas")) },
                leadingIcon = { LucideIcon("Layers", 20.dp, tint = LocalContentColor.current) },
                trailingIcon = if (destination.selected == null) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null) }) else null,
                onClick = { open = false; destination.choose(null) },
            )
            destination.groups.forEach { group ->
                DropdownMenuItem(
                    text = { Text(group.name) },
                    leadingIcon = { LucideIcon("Folder", 20.dp, tint = LocalContentColor.current) },
                    trailingIcon = if (destination.selected == group.id) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null) }) else null,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(start = (12 + group.depth * 16).dp, end = 12.dp),
                    onClick = { open = false; destination.choose(group.id) },
                )
            }
        }
    }
}

/** The armed tool's full style list for its next mark, in a sheet over the editor. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StyleSheet(tool: String, model: CanvasEditorModel, onDismiss: () -> Unit) {
    var pickingIcon by remember { mutableStateOf(false) }
    val style = model.styles[tool].orEmpty()
    fun update(patch: Map<String, kotlinx.serialization.json.JsonElement>) {
        model.styles = model.styles + (tool to (model.styles[tool].orEmpty() + patch))
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        if (pickingIcon) {
            IconPicker(IconChoice((style["icon"] as? JsonPrimitive)?.content ?: "MapPin", "lucide", "ink"), { choice ->
                update(mapOf("icon" to JsonPrimitive(choice.icon)))
                pickingIcon = false
            }, Modifier.heightIn(max = 560.dp), lucideOnly = true)
            return@ModalBottomSheet
        }
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(t("canvases.toolbar.tools.$tool"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 16.dp))
            if (hasStyleOption(tool, "icon")) Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { pickingIcon = true }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t("canvases.annotations.icon"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                LucideIcon((style["icon"] as? JsonPrimitive)?.content ?: "MapPin", 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CanvasStyleRows(tool, { style[it] }, ::update)
        }
    }
}

@Composable
private fun SelectButton(selected: Boolean, onSelect: () -> Unit) {
    val name = t("canvases.toolbar.select")
    IconToggleButton(
        checked = selected,
        onCheckedChange = { onSelect() },
        colors = IconButtonDefaults.iconToggleButtonColors(
            checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
            checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        modifier = Modifier.semantics { contentDescription = name },
    ) {
        LucideIcon("MousePointer2", 20.dp, tint = LocalContentColor.current)
    }
}

@Composable
private fun ToolButton(tools: CanvasTools, slot: List<String>, tool: String, selected: Boolean) {
    var menu by remember { mutableStateOf(false) }
    val name = t("canvases.toolbar.tools.$tool")
    val more = t("canvases.toolbar.advanced")
    Box {
        IconToggleButton(
            checked = selected,
            onCheckedChange = { if (slot.size > 1 && selected) menu = true else tools.arm(tool) },
            colors = IconButtonDefaults.iconToggleButtonColors(
                checkedContainerColor = MaterialTheme.colorScheme.primary,
                checkedContentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            modifier = Modifier
                .semantics {
                    contentDescription = name
                    if (slot.size > 1) stateDescription = more
                }
                .pointerInput(slot) { detectTapGestures(onLongPress = { if (slot.size > 1) menu = true }) },
        ) {
            LucideIcon(TOOL_GLYPHS[tool] ?: "MapPin", 20.dp, tint = LocalContentColor.current)
        }
        if (slot.size > 1) Box(
            Modifier.align(Alignment.BottomEnd).padding(end = 8.dp, bottom = 8.dp).size(4.dp)
                .background(LocalContentColor.current.copy(alpha = 0.6f), RoundedCornerShape(topStart = 4.dp)),
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            slot.forEach { option ->
                val disabled = option in setOf("route", "isochrone") && !tools.canRoute
                DropdownMenuItem(
                    text = { Text(t("canvases.toolbar.tools.$option")) },
                    leadingIcon = { LucideIcon(TOOL_GLYPHS[option] ?: "MapPin", 20.dp, tint = LocalContentColor.current) },
                    enabled = !disabled,
                    onClick = {
                        menu = false
                        tools.arm(option)
                    },
                )
            }
            if (slot.any { it in setOf("route", "isochrone") } && !tools.canRoute) {
                Text(
                    t("canvases.toolbar.hints.routingUnavailable"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.widthIn(max = 240.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}
