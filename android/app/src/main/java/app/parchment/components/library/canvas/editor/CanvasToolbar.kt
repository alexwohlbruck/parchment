package app.parchment.components.library.canvas.editor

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
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
 * The floating tool bar above the sheet: the hint, then the tools, with the armed tool's style at its end. Done rides
 * beside it while a shape is in progress. Grouped slots remember the last tool used and open their menu on a second
 * tap or a long press.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CanvasToolbar(tools: CanvasTools, model: CanvasEditorModel, destination: DestinationChoice, modifier: Modifier = Modifier) {
    val armed = model.drawing.tool
    var styling by remember { mutableStateOf(false) }
    val narrow = LocalConfiguration.current.screenWidthDp < 360
    Column(modifier.widthIn(max = 560.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        val hint = armed?.takeIf { it !in setOf("pin", "erase") && !tools.placesByCrosshair && model.drawing.positions.isEmpty() && tools.stroke.isEmpty() }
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
        val finishing = tools.drawingInProgress && armed !in TOOL_AUTOCOMPLETES && armed != "isochrone"
        val toolbarModifier = if (narrow) Modifier.horizontalScroll(rememberScrollState()) else Modifier
        val content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
            SelectButton(selected = armed == null, onSelect = tools::disarm)
            TOOL_SLOTS.forEachIndexed { index, slot ->
                val tool = if (armed != null && armed in slot) armed else tools.slotTool(index)
                ToolButton(tools, slot, tool, selected = armed == tool)
            }
            if (armed != null && TOOL_STYLE_OPTIONS[armed].orEmpty().isNotEmpty()) StyleSwatch(tools, model, armed) { styling = true }
        }
        if (finishing) {
            HorizontalFloatingToolbar(
                expanded = true,
                floatingActionButton = {
                    FloatingToolbarDefaults.VibrantFloatingActionButton(onClick = { if (tools.canFinish) tools.finish() }) {
                        Icon(painterResource(R.drawable.ic_check), contentDescription = t("general.done"))
                    }
                },
                modifier = toolbarModifier,
                content = content,
            )
        } else {
            HorizontalFloatingToolbar(expanded = true, modifier = toolbarModifier, content = content)
        }
    }
    if (styling && armed != null) StyleSheet(armed, tools, model, destination) { styling = false }
}

/** The armed tool's colour, opening its style; a spinner while an engine answers. */
@Composable
private fun StyleSwatch(tools: CanvasTools, model: CanvasEditorModel, tool: String, openStyle: () -> Unit) {
    val style = model.styles[tool].orEmpty()
    val color = cssColor(themeColorHex(styleColor(tool) { style[it] }))
    val label = t("general.style")
    IconButton(onClick = openStyle, modifier = Modifier.semantics { contentDescription = label }) {
        if (tools.pending) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Box(Modifier.size(22.dp).background(color, CircleShape).border(2.dp, MaterialTheme.colorScheme.surface, CircleShape))
    }
}

/** Route's mode as a segmented row, in the style sheet. */
@Composable
private fun RouteModes(tools: CanvasTools) {
    val modes = listOf("walking", "cycling", "driving")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        modes.forEachIndexed { i, mode ->
            SegmentedButton(
                selected = tools.routeMode == mode,
                onClick = { tools.chooseRouteMode(mode) },
                shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                icon = { LucideIcon(ROUTE_MODE_GLYPHS.getValue(mode), 18.dp, tint = LocalContentColor.current) },
                label = { Text(t("directions.modes.$mode"), maxLines = 1) },
            )
        }
    }
}

/** Travel time's mode and minutes, as two menu rows in the style sheet. */
@Composable
private fun ReachOptions(tools: CanvasTools) {
    var modes by remember { mutableStateOf(false) }
    var minutes by remember { mutableStateOf(false) }
    Box {
        val label = t(ISOCHRONE_LABELS.getValue(tools.isochroneMode))
        SheetRow(label, onClick = { modes = true }) {
            LucideIcon(ISOCHRONE_GLYPHS.getValue(tools.isochroneMode), 20.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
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
        SheetRow(t("isochrone.minutes", count = tools.isochroneMinutes), onClick = { minutes = true }) {}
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
        SheetRow(title, onClick = { open = true }, Modifier.semantics { stateDescription = name }) {
            LucideIcon(if (destination.selected == null) "Layers" else "Folder", 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(name, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, modifier = Modifier.padding(start = 8.dp).widthIn(max = 160.dp))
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

/** A 48 dp row in the style sheet: a label, then its value at the end. */
@Composable
private fun SheetRow(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, value: @Composable () -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        value()
    }
}

/** The armed tool's settings for its next mark, in a sheet over the editor: its mode, then its style, then where it goes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StyleSheet(tool: String, tools: CanvasTools, model: CanvasEditorModel, destination: DestinationChoice, onDismiss: () -> Unit) {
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
            if (tool == "route") RouteModes(tools)
            if (tool == "isochrone") ReachOptions(tools)
            if (hasStyleOption(tool, "icon")) Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable { pickingIcon = true }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(t("canvases.annotations.icon"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                LucideIcon((style["icon"] as? JsonPrimitive)?.content ?: "MapPin", 22.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            CanvasStyleRows(tool, { style[it] }, ::update)
            if (destination.groups.isNotEmpty() && !tools.drawingInProgress) DestinationButton(destination)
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
