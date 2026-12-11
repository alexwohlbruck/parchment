package app.parchment.components.map.layers

import app.parchment.services.connectivity.ConnectivityStatus
import app.parchment.LocalAppContainer
import androidx.compose.animation.AnimatedContent
import app.parchment.components.ui.rememberSharedAxisX
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.sheet.ContentSheet
import app.parchment.components.sheet.SheetDetent
import app.parchment.components.sheet.rememberBottomSheetState
import app.parchment.types.SheetMeta
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope

enum class LayersTab(val label: Int) {
    Map(R.string.layers__selector__tabs__map),
    Collections(R.string.layers__selector__tabs__collections),
    Canvases(R.string.layers__selector__tabs__canvases),
}

/** The drag handle above the tabs, as `BottomSheetDefaults.DragHandle` lays it out. */
private val DRAG_HANDLE_HEIGHT = 48.dp

/** The fitted height never shows less of the active tab than this. */
private val MIN_CONTENT_HEIGHT = 260.dp

/**
 * The layer selector the Layers control opens, as the web's `LayerSelector.vue`: a standard sheet over
 * whatever sheet is showing, fitted to its tab row and the active tab, or full. It isn't a route.
 * [expand] is a debug launch's rows to start expanded.
 */
@Composable
fun LayersSheet(
    initialTab: LayersTab,
    expand: Set<String>,
    showAllLayers: Boolean,
    full: Boolean,
    onDismiss: () -> Unit,
) {
    val state = rememberBottomSheetState(SheetDetent.Hidden)
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    var tab by remember { mutableStateOf(initialTab) }
    var tabRowHeight by remember { mutableIntStateOf(0) }
    var contentHeight by remember { mutableIntStateOf(0) }
    val fitted = with(density) {
        DRAG_HANDLE_HEIGHT + tabRowHeight.toDp() + maxOf(contentHeight.toDp(), MIN_CONTENT_HEIGHT)
    }
    val currentDismiss by rememberUpdatedState(onDismiss)
    val canvasList by app.parchment.LocalAppContainer.current.canvasesStore.canvases.collectAsStateWithLifecycle()
    val canvasCount = canvasList.count { it.archivedAt == null }
    val close: () -> Unit = { scope.launch { state.animateTo(SheetDetent.Hidden) } }

    LaunchedEffect(Unit) {
        state.animateTo(if (full) SheetDetent.Full else SheetDetent.Peek)
        snapshotFlow { state.detent }.collect { if (it == SheetDetent.Hidden) currentDismiss() }
    }

    ContentSheet(
        state = state,
        meta = SheetMeta(peekDp = fitted.value.roundToInt(), half = null),
        hideable = true,
        canGoBack = false,
        closeOnBack = true,
        onBack = close,
        onClose = close,
    ) {
        Column(Modifier.fillMaxWidth()) {
            PrimaryTabRow(
                selectedTabIndex = tab.ordinal,
                containerColor = Color.Transparent,
                modifier = Modifier.onSizeChanged { tabRowHeight = it.height },
            ) {
                for (entry in LayersTab.entries) {
                    Tab(
                        selected = tab == entry,
                        onClick = { tab = entry },
                        text = { TabLabel(stringResource(entry.label), count = if (entry == LayersTab.Canvases) canvasCount else 0) },
                        selectedContentColor = MaterialTheme.colorScheme.primary,
                        unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                Column(Modifier.fillMaxWidth().onSizeChanged { contentHeight = it.height }) {
                    val axis = rememberSharedAxisX()
                    AnimatedContent(tab, transitionSpec = { axis.between(ahead = targetState.ordinal > initialState.ordinal) }, label = "layers-tab") { tab ->
                    when (tab) {
                        LayersTab.Map -> LayersMapTab(expand, showAllLayers)
                        LayersTab.Collections -> LayersCollectionsTab {
                            EmptyTab(
                                R.drawable.ic_bookmark,
                                R.string.layers__selector__emptyCollections__title,
                                R.string.layers__selector__emptyCollections__description,
                            )
                        }
                        LayersTab.Canvases -> LayersCanvasesTab {
                            // Canvases can be made offline and sync later, so offline says so (`offline-actions`).
                            val offline = LocalAppContainer.current.connectivityStore.status.collectAsStateWithLifecycle().value != ConnectivityStatus.Online
                            EmptyTab(
                                if (offline) R.drawable.ic_wifi_off else R.drawable.ic_brush,
                                if (offline) R.string.offline__emptyState__title else R.string.canvases__empty__title,
                                if (offline) R.string.offline__emptyState__descriptionCreatable else R.string.canvases__empty__description,
                            )
                        }
                    }
                    }
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
            }
        }
    }
}

/** A tab's name, with its item count as a badge only when there is one. */
@Composable
private fun TabLabel(text: String, count: Int) {
    if (count == 0) {
        Text(text)
        return
    }
    BadgedBox(badge = { Badge { Text(count.toString()) } }) { Text(text) }
}

@Composable
private fun EmptyTab(icon: Int, title: Int, description: Int) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            stringResource(description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
