package app.parchment.components.library.layers

import app.parchment.components.ui.groupedContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import androidx.navigation3.ui.NavDisplay
import androidx.navigation3.runtime.NavEntry
import app.parchment.components.ui.BackCommit
import app.parchment.components.ui.predictiveBackPage
import app.parchment.components.ui.rememberPredictiveBack
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.rememberSharedAxisX
import app.parchment.components.ui.t
import app.parchment.lib.layers.LayerStoreItem
import kotlinx.coroutines.launch

/** `LayerStoreDialog`: a full-screen dialog with a grid of bundles; a card's detail replaces the grid, with a back arrow. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerStoreDialog(onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val edits = container.layerEditsStore
    val library by container.layersStore.library.collectAsStateWithLifecycle()
    val items = remember(library) { edits.storeItems() }
    var openId by remember { mutableStateOf<String?>(null) }
    val open = items.firstOrNull { it.templateId == openId }
    val axis = rememberSharedAxisX()
    val pages = listOfNotNull(STORE_GRID, open?.templateId)
    val dismissBack = rememberPredictiveBack(enabled = open == null, commit = BackCommit.Exit, onBack = onDismiss)

    Dialog(onDismissRequest = { if (openId != null) openId = null else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PageScaffold(
            modifier = Modifier.predictiveBackPage(dismissBack),
            topBar = {
                PageTopAppBar(
                    title = { Text(open?.name ?: t("layers.store.title"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = { if (open != null) openId = null else onDismiss() }) {
                            Icon(
                                painterResource(if (open != null) R.drawable.ic_arrow_back else R.drawable.ic_close),
                                contentDescription = t(if (open != null) "layers.store.back" else "general.close"),
                            )
                        }
                    },
                )
            },
        ) { padding ->
            NavDisplay(
                backStack = pages,
                onBack = { openId = null },
                modifier = Modifier.padding(padding),
                transitionSpec = { axis.forward() },
                popTransitionSpec = { axis.backward() },
                predictivePopTransitionSpec = { axis.backward() },
                entryProvider = { key ->
                    NavEntry(key) {
                        val item = items.firstOrNull { it.templateId == key }
                        if (item == null) StoreGrid(items) { openId = it.templateId } else StoreDetail(item)
                    }
                },
            )
        }
    }
}

private const val STORE_GRID = "store"

@Composable
private fun StoreGrid(items: List<LayerStoreItem>, onOpen: (LayerStoreItem) -> Unit) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(160.dp),
        contentPadding = PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Text(t("layers.store.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        when {
            items.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) { Notice(t("layers.store.empty")) }
            items.all { it.added } -> item(span = { GridItemSpan(maxLineSpan) }) { Notice(t("layers.store.allAdded")) }
        }
        items(items, key = { it.templateId }) { item -> StoreCard(item, onOpen) }
    }
}

@Composable
private fun Notice(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 8.dp))
}

/** `LayerStoreCard`: icon with a check once added, name, two lines of description, the layer count and Add. */
@Composable
private fun StoreCard(item: LayerStoreItem, onOpen: (LayerStoreItem) -> Unit) {
    Card(onClick = { onOpen(item) }, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            AddedIcon(item, ItemIconSize.Md)
            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                item.description.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                minLines = 2,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(t("layers.store.layers", count = item.layers.size), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            AddButton(item, Modifier.fillMaxWidth())
        }
    }
}

/** `LayerStoreDetail`: a large icon, the description, Add, and the layers it brings by subgroup. */
@Composable
private fun StoreDetail(item: LayerStoreItem) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                AddedIcon(item, ItemIconSize.Lg)
                item.description?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                AddButton(item)
                Spacer(Modifier.height(4.dp))
                Text(t("layers.store.includes", count = item.layers.size), style = MaterialTheme.typography.titleSmall)
            }
        }
        item.layers.groupBy { it.groupName }.forEach { (groupName, layers) ->
            groupName?.let { name ->
                item(key = "group:$name") {
                    Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
                }
            }
            items(layers, key = { it.templateId }) { layer ->
                Row(Modifier.fillMaxWidth().height(40.dp), verticalAlignment = Alignment.CenterVertically) {
                    ItemIcon(layer.icon ?: "Layers", size = ItemIconSize.Sm, variant = ItemIconVariant.Ghost)
                    Spacer(Modifier.width(12.dp))
                    Text(layer.name, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    }
}

@Composable
private fun AddedIcon(item: LayerStoreItem, size: ItemIconSize) {
    Box {
        ItemIcon(item.icon ?: "Layers", size = size, variant = ItemIconVariant.Ghost)
        if (item.added) {
            Box(
                Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(16.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(12.dp)) }
        }
    }
}

/** Add, or Added with a check and nothing to tap. */
@Composable
private fun AddButton(item: LayerStoreItem, modifier: Modifier = Modifier) {
    val edits = LocalAppContainer.current.layerEditsStore
    val scope = rememberCoroutineScope()
    FilledTonalButton(
        onClick = { scope.launch { edits.addStoreItem(item) } },
        enabled = !item.added,
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        modifier = modifier,
    ) {
        LucideIcon(if (item.added) "Check" else "Plus", 18.dp, tint = LocalContentColor.current)
        Spacer(Modifier.width(8.dp))
        Text(t(if (item.added) "layers.store.inLibrary" else "layers.store.add"))
    }
}
