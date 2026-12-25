package app.parchment.components.library.canvas.editor

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.LucideIcon
import app.parchment.components.sheet.SHEET_ACTIONS_INSET
import app.parchment.components.ui.t
import app.parchment.lib.canvas.CANVAS_MAP_SETTING_KEYS
import app.parchment.lib.geofile.GeoFormat
import app.parchment.types.SavedCanvas
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull

private val SETTING_LABELS = mapOf(
    "objects3d" to "3dObjects", "terrain3d" to "3dTerrain", "hdRoads" to "hdRoads", "indoorMaps" to "indoorMaps",
    "poiLabels" to "poiLabels", "roadLabels" to "roadLabels", "transitLabels" to "transitLabels", "placeLabels" to "placeLabels",
)

/** The header menu's actions. */
class EditorMenuActions(
    val mapSettings: JsonObject?,
    val currentSettings: () -> JsonObject,
    val setMapSettings: (JsonObject?) -> Unit,
    val hasView: Boolean,
    val setView: () -> Unit,
    val clearView: () -> Unit,
    val details: () -> Unit,
    val export: (GeoFormat) -> Unit,
    val archived: Boolean,
    val archive: () -> Unit,
    val delete: () -> Unit,
)

/** Undo and Redo for the header, as Keep's drawing puts them in its top bar. */
class EditorHistory(val canUndo: Boolean, val canRedo: Boolean, val undo: () -> Unit, val redo: () -> Unit)

/** The canvas's icon with the save badge, its name with a lock when private, the description, Undo, Redo and the More menu. */
@Composable
fun CanvasEditorHeader(canvas: SavedCanvas, name: String, status: SaveStatus, history: EditorHistory, actions: EditorMenuActions) {
    Row(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = SHEET_ACTIONS_INSET, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box {
            DataItemIcon(canvas.icon ?: "Map", "lucide", canvas.iconColor ?: "iris", size = ItemIconSize.Sm)
            SaveBadge(status, Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp))
        }
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                if (canvas.isPrivate) LucideIcon("Lock", 14.dp, Modifier.padding(start = 4.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            canvas.description?.takeIf { it.isNotEmpty() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = history.undo, enabled = history.canUndo) {
            Icon(painterResource(R.drawable.ic_undo), contentDescription = t("canvases.toolbar.undoEdit"))
        }
        IconButton(onClick = history.redo, enabled = history.canRedo) {
            Icon(painterResource(R.drawable.ic_redo), contentDescription = t("canvases.toolbar.redoEdit"))
        }
        EditorMenu(actions)
    }
}

@Composable
private fun SaveBadge(status: SaveStatus, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (glyph, tint) = when (status) {
        SaveStatus.Saving -> "CloudUpload" to scheme.onSurfaceVariant
        SaveStatus.SavedLocally -> "CloudOff" to scheme.tertiary
        SaveStatus.Saved -> "Cloud" to scheme.onSurfaceVariant
    }
    val label = t(when (status) {
        SaveStatus.Saving -> "canvases.saving"
        SaveStatus.SavedLocally -> "canvases.savedLocally"
        SaveStatus.Saved -> "canvases.saved"
    })
    val pulse by rememberInfiniteTransition(label = "saving").animateFloat(0.4f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse")
    Box(
        modifier
            .size(18.dp)
            .background(scheme.surfaceContainerHigh, CircleShape)
            .semantics {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
            },
        contentAlignment = Alignment.Center,
    ) {
        LucideIcon(glyph, 12.dp, Modifier.alpha(if (status == SaveStatus.Saving) pulse else 1f), tint = tint)
    }
}

@Composable
private fun EditorMenu(actions: EditorMenuActions) {
    var open by remember { mutableStateOf(false) }
    var page by remember { mutableStateOf<String?>(null) }
    fun close() {
        open = false
        page = null
    }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = ::close) {
            when (page) {
                "settings" -> MapAppearance(actions)
                "export" -> GeoFormat.entries.forEach { format ->
                    DropdownMenuItem(text = { Text(t("geoFile.formats.${format.id}")) }, onClick = { close(); actions.export(format) })
                }
                else -> {
                    DropdownMenuItem(
                        text = { Text(t("canvases.mapSettings.title")) },
                        leadingIcon = { LucideIcon("SlidersHorizontal", 20.dp, tint = if (actions.mapSettings != null) MaterialTheme.colorScheme.primary else LocalContentColor.current) },
                        trailingIcon = { LucideIcon("ChevronRight", 18.dp, tint = LocalContentColor.current) },
                        onClick = { page = "settings" },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(text = { Text(t("canvases.view.set")) }, leadingIcon = { LucideIcon("Crosshair", 20.dp, tint = LocalContentColor.current) }, onClick = { close(); actions.setView() })
                    if (actions.hasView) DropdownMenuItem(text = { Text(t("canvases.view.clear")) }, leadingIcon = { LucideIcon("RotateCcw", 20.dp, tint = LocalContentColor.current) }, onClick = { close(); actions.clearView() })
                    DropdownMenuItem(text = { Text(t("canvases.dialog.editTitle")) }, leadingIcon = { LucideIcon("Pencil", 20.dp, tint = LocalContentColor.current) }, onClick = { close(); actions.details() })
                    DropdownMenuItem(
                        text = { Text(t("geoFile.export")) },
                        leadingIcon = { LucideIcon("Download", 20.dp, tint = LocalContentColor.current) },
                        trailingIcon = { LucideIcon("ChevronRight", 18.dp, tint = LocalContentColor.current) },
                        onClick = { page = "export" },
                    )
                    DropdownMenuItem(
                        text = { Text(t(if (actions.archived) "general.unarchive" else "general.archive")) },
                        leadingIcon = { LucideIcon(if (actions.archived) "ArchiveRestore" else "Archive", 20.dp, tint = LocalContentColor.current) },
                        onClick = { close(); actions.archive() },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text = { Text(t("general.delete"), color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { close(); actions.delete() },
                    )
                }
            }
        }
    }
}

/** Custom for this canvas, then one switch per setting, disabled showing the app's values while the override is off. */
@Composable
private fun MapAppearance(actions: EditorMenuActions) {
    val overriding = actions.mapSettings != null
    val shown = actions.mapSettings ?: actions.currentSettings()
    SwitchItem(t("canvases.mapSettings.override"), overriding, enabled = true) { on -> actions.setMapSettings(if (on) actions.currentSettings() else null) }
    HorizontalDivider()
    for (key in CANVAS_MAP_SETTING_KEYS) {
        val value = (shown[key] as? JsonPrimitive)?.booleanOrNull ?: true
        SwitchItem(t("settings.mapSettings.configuration.${SETTING_LABELS.getValue(key)}"), value, enabled = overriding) { on ->
            actions.mapSettings?.let { actions.setMapSettings(JsonObject(it + (key to JsonPrimitive(on)))) }
        }
    }
}

@Composable
private fun SwitchItem(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        trailingIcon = { Switch(checked = checked, onCheckedChange = onChange, enabled = enabled, modifier = Modifier.semantics { contentDescription = label }) },
        onClick = { if (enabled) onChange(!checked) },
        enabled = enabled,
    )
}
