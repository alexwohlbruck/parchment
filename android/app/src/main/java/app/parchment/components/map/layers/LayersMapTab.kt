package app.parchment.components.map.layers

import app.parchment.lib.map.MapEngineId
import app.parchment.lib.map.draws
import app.parchment.components.ui.groupedContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.AppContainer
import app.parchment.LocalAppContainer
import app.parchment.components.ui.t
import app.parchment.lib.recents.RECENT_PLACES_TOGGLE_ID
import app.parchment.R
import app.parchment.lib.imagery.availableImagery
import app.parchment.lib.imagery.resolveImageryStack
import app.parchment.lib.layers.SELECTABLE_TEMPLATES
import app.parchment.lib.layers.GroupTreeNode
import app.parchment.lib.layers.Layer
import app.parchment.lib.layers.LayerGroup
import app.parchment.lib.layers.LayerLibrary
import app.parchment.lib.layers.findGroupNode
import app.parchment.lib.transit.TRANSIT_GROUP_ID
import app.parchment.lib.transit.TransitClassGroup
import app.parchment.stores.MapSettings

private val TransitClassGroup.label
    get() = when (this) {
        TransitClassGroup.Rail -> R.string.layers__transit__rail
        TransitClassGroup.Bus -> R.string.layers__transit__bus
        TransitClassGroup.Ferry -> R.string.layers__transit__ferry
        TransitClassGroup.Other -> R.string.layers__transit__other
    }

/** Base map, Overlays and, while a temporal layer reads it, Time. */
@Composable
fun LayersMapTab(initiallyExpanded: Set<String>, showAllLayers: Boolean) {
    val container = LocalAppContainer.current
    val settings by container.mapStore.settings.collectAsStateWithLifecycle()
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val overrides by container.layersStore.layerVisibility.collectAsStateWithLifecycle()
    val catalog by container.layerAppearanceStore.catalog.collectAsStateWithLifecycle()
    val chosen by container.layerAppearanceStore.chosen.collectAsStateWithLifecycle()
    val timeActive by container.mapTimeStore.active.collectAsStateWithLifecycle()
    val engine by container.mapEngineStore.engine.collectAsStateWithLifecycle()
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val imageryAvailable = remember(settings.satelliteImagery, library) {
        resolveImageryStack(settings.satelliteImagery, availableImagery(library.layers, photorealistic = false)).isNotEmpty()
    }

    val transitFilters = TransitClassGroup.entries.map { group ->
        val visible = overrides[group.rowId] ?: true
        SelectorNode(group.rowId, stringResource(group.label), null, visible, { container.layersStore.setLayerVisible(group.rowId, it) })
    }
    val labels = SelectorNodeLabels(stringResource(R.string.layers__selector__pois), stringResource(R.string.layers__selector__labels))
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()
    val recentPlaces = SelectorNode(
        RECENT_PLACES_TOGGLE_ID,
        t("layers.selector.recentPlaces"),
        "History",
        overrides[RECENT_PLACES_TOGGLE_ID] ?: true,
        { container.layersStore.setLayerVisible(RECENT_PLACES_TOGGLE_ID, it) },
    )
    val nodes = remember(settings, library, chosen, catalog, transitFilters.map { it.visible }, showAllLayers, labels, engine) {
        mapLayerNodes(container, settings, library, labels, transitFilters, showAllLayers) { id, open ->
            expanded = if (open) expanded + id else expanded - id
        }.drawnBy(engine)
    }

    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Section(stringResource(R.string.layers__selector__baseMap)) {
            BasemapPicker(settings.storedBasemap, imageryAvailable, container.mapStore::setBasemap)
        }
        Section(stringResource(R.string.layers__selector__overlays)) {
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.groupedContainer) {
                Column(Modifier.padding(vertical = 4.dp)) {
                    for (node in withRecentPlaces(nodes, if (engine == MapEngineId.MapLibre) 2 else 0, signedIn, recentPlaces)) {
                        LayerSelectorRow(node, node.id in expanded, catalog) {
                            expanded = if (node.id in expanded) expanded - node.id else expanded + node.id
                        }
                    }
                }
            }
        }
        if (timeActive) {
            Section(stringResource(R.string.layers__time__title)) { MapTimeControl(container.mapTimeStore) }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp).semantics { heading() },
        )
        content()
    }
}

/** Recent places (13d) after the [first] rows, POIs and Labels, signed in only: the slot 09 left. */
private fun withRecentPlaces(nodes: List<SelectorNode>, first: Int, signedIn: Boolean, recentPlaces: SelectorNode): List<SelectorNode> =
    if (!signedIn) nodes else nodes.take(first) + recentPlaces + nodes.drop(first)

/** The rows whose layers [engine] draws, and the groups that still have one. */
private fun List<SelectorNode>.drawnBy(engine: MapEngineId): List<SelectorNode> = mapNotNull { node ->
    if (engine.draws(node.id)) return@mapNotNull node
    val children = node.children.drawnBy(engine)
    if (children.isEmpty()) null else SelectorNode(node.id, node.name, node.icon, node.visible, node.onToggle, children = children)
}

private data class SelectorNodeLabels(val pois: String, val labels: String)

/**
 * The Overlays list, as the web's `mapLayerNodes`: POIs and Labels, then each top-level item by order,
 * skipping hidden and empty groups and anything this app can't draw (unless [showAll], for debugging).
 */
private fun mapLayerNodes(
    container: AppContainer,
    settings: MapSettings,
    library: LayerLibrary,
    labels: SelectorNodeLabels,
    transitFilters: List<SelectorNode>,
    showAll: Boolean,
    setExpanded: (String, Boolean) -> Unit,
): List<SelectorNode> {
    val mapStore = container.mapStore
    val nodes = mutableListOf(
        SelectorNode("basemap-pois", labels.pois, "MapPin", settings.poiLabels, { on -> mapStore.update { it.copy(poiLabels = on) } }),
        SelectorNode("basemap-labels", labels.labels, "Type", settings.roadLabels || settings.placeLabels, mapStore::setLabels),
    )
    for (item in library.mainItems) {
        if (!showAll && !item.custom && item.id !in SELECTABLE_TEMPLATES) continue
        when (item) {
            is LayerGroup -> {
                val node = findGroupNode(item.id, library.tree) ?: continue
                if (!node.group.showInLayerSelector || library.groupTotalLayerCount(item.id) == 0) continue
                nodes += if (item.custom) customGroupNode(container, node)
                else builtInLayerNode(container, node, transitFilters.takeIf { item.id == TRANSIT_GROUP_ID }.orEmpty(), setExpanded)
            }
            is Layer -> {
                if (item.groupId != null || !item.showInLayerSelector) continue
                nodes += layerNode(container, item)
            }
        }
    }
    return nodes
}

private fun layerNode(container: AppContainer, layer: Layer) =
    SelectorNode(layer.id, layer.name, layer.icon, layer.visible, { container.layersStore.setLayerVisible(layer.id, it) })

/** The user's own group (`groupNode`): its layers and groups as rows, by order, then name. */
private fun customGroupNode(container: AppContainer, node: GroupTreeNode): SelectorNode {
    val children = (node.layers.filter { it.showInLayerSelector }.map { it.order to layerNode(container, it) } +
        node.children.map { it.group.order to customGroupNode(container, it) })
        .sortedWith(compareBy<Pair<Double, SelectorNode>> { it.first }.thenBy { it.second.name })
        .map { it.second }
    return SelectorNode(node.id, node.group.name, node.group.icon, node.group.visible,
        { container.layersStore.setGroupVisible(node.id, it) }, children = children)
}

/** A built-in group is one switch: its children become appearances and filters rather than rows. */
private fun builtInLayerNode(
    container: AppContainer,
    node: GroupTreeNode,
    filters: List<SelectorNode>,
    setExpanded: (String, Boolean) -> Unit,
): SelectorNode {
    val appearances = container.layerAppearanceStore
    val options = appearances.catalog.value.of(node.id)
    val hasOptions = options.size > 1 || filters.isNotEmpty()
    return SelectorNode(
        id = node.id,
        name = node.group.name,
        icon = node.group.icon,
        visible = node.group.visible,
        appearances = options,
        appearance = appearances.appearanceOf(node.id),
        onAppearance = { appearances.setAppearance(node.id, it) },
        filters = filters,
        onToggle = { visible ->
            if (visible && hasOptions) setExpanded(node.id, true)
            appearances.setLayerVisible(node.id, visible)
        },
    )
}
