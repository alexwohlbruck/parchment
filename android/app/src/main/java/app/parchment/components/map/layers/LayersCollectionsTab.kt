package app.parchment.components.map.layers

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.library.DataItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.t
import app.parchment.lib.layers.COLLECTION_LAYER_PREFIX
import app.parchment.lib.layers.SAVED_PLACES_GROUP_ID
import app.parchment.lib.layers.buildSavedPlacesProjection
import app.parchment.lib.canvas.CANVASES_GROUP_ID
import app.parchment.lib.canvas.buildCanvasesProjection

/** `LayerSelector`'s Collections tab: the saved-places switch, then a row per collection, Frequents and Unfiled. */
@Composable
fun LayersCollectionsTab(empty: @Composable () -> Unit) {
    val container = LocalAppContainer.current
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    val bookmarks by container.bookmarksStore.bookmarks.collectAsStateWithLifecycle()
    val points by container.privatePointsStore.points.collectAsStateWithLifecycle()
    val layerOverrides by container.layersStore.layerVisibility.collectAsStateWithLifecycle()
    val groupOverrides by container.layersStore.groupVisibility.collectAsStateWithLifecycle()
    val strings = container.strings
    val projection = buildSavedPlacesProjection(
        collections, bookmarks, layerOverrides, groupOverrides,
        strings.t("layers.savedPlaces.frequents"), strings.t("layers.savedPlaces.uncategorized"), strings.t("layers.savedPlaces.group"),
        strings.t("layers.savedPlaces.locked"), strings.t("library.entities.collections.untitled"),
    )
    val group = projection.group
    if (collections.none { it.archivedAt == null } || group == null) return empty()
    val total = bookmarks.size + points.values.sumOf { it.size }
    val byLayer = collections.associateBy { "$COLLECTION_LAYER_PREFIX${it.id}" }

    Column(Modifier.fillMaxWidth()) {
        SelectorRow(
            name = t("layers.selector.savedPlaces"),
            detail = t("layers.selector.placeCount", mapOf("count" to total)),
            icon = { DataItemIcon("Bookmark", "lucide", "parchment", size = ItemIconSize.Xs, variant = ItemIconVariant.Ghost) },
            checked = group.visible,
            enabled = true,
        ) { container.layersStore.setGroupVisible(SAVED_PLACES_GROUP_ID, it) }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        projection.layers.forEach { layer ->
            val meta = projection.meta[layer.id]
            val locked = byLayer[layer.id]?.locked == true
            SelectorRow(
                name = layer.name,
                detail = null,
                icon = { DataItemIcon(layer.icon, meta?.iconPack, meta?.iconColor ?: "parchment", size = ItemIconSize.Xs, variant = if (meta?.iconColor == null) ItemIconVariant.Ghost else ItemIconVariant.Solid) },
                checked = layer.visible && !locked,
                enabled = group.visible && !locked,
            ) { container.layersStore.setLayerVisible(layer.id, it) }
        }
    }
}

/** `LayerSelector`'s Canvases tab: the master switch, then a row per canvas sharing the Library's Show on the map. */
@Composable
fun LayersCanvasesTab(empty: @Composable () -> Unit) {
    val container = LocalAppContainer.current
    val store = container.canvasesStore
    val canvases by store.canvases.collectAsStateWithLifecycle()
    val activeIds by store.activeIds.collectAsStateWithLifecycle()
    val editingId by store.editingId.collectAsStateWithLifecycle()
    val groupOverrides by container.layersStore.groupVisibility.collectAsStateWithLifecycle()
    val projection = buildCanvasesProjection(canvases, activeIds, editingId, groupOverrides) ?: return empty()
    Column(Modifier.fillMaxWidth()) {
        SelectorRow(
            name = t("layers.selector.showCanvases"),
            detail = t("layers.selector.canvasItemCount", count = projection.total),
            icon = { DataItemIcon("Shapes", "lucide", "parchment", size = ItemIconSize.Xs, variant = ItemIconVariant.Ghost) },
            checked = projection.groupVisible,
            enabled = true,
        ) { container.layersStore.setGroupVisible(CANVASES_GROUP_ID, it) }
        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
        projection.rows.forEach { row ->
            SelectorRow(
                name = store.displayName(row.canvas).takeUnless { row.canvas.undecryptable } ?: t("layers.savedPlaces.locked"),
                detail = t("layers.selector.canvasItemCount", count = row.count),
                icon = { DataItemIcon(row.canvas.icon ?: "Map", "lucide", row.canvas.iconColor ?: "iris", size = ItemIconSize.Xs) },
                checked = row.active,
                enabled = projection.groupVisible && !row.canvas.undecryptable,
            ) { store.setActive(row.canvas.id, it) }
        }
    }
}

@Composable
private fun SelectorRow(name: String, detail: String?, icon: @Composable () -> Unit, checked: Boolean, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        icon()
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Switch(checked = checked, onCheckedChange = onToggle, enabled = enabled, modifier = Modifier.semantics { contentDescription = name })
    }
}
