package app.parchment.components.place

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.place.details.DetailHandlers
import app.parchment.components.place.details.DetailsList
import app.parchment.components.place.details.PlaceDisplayChips
import app.parchment.components.place.gallery.PlaceGallery
import app.parchment.components.place.header.PlaceActions
import app.parchment.components.place.header.PlaceHeader
import app.parchment.components.place.sources.PlaceSources
import app.parchment.components.sheet.LocalSheetControls
import app.parchment.components.sheet.SheetActionButtons
import app.parchment.components.ui.shimmer
import app.parchment.lib.place.galleryPhotos
import app.parchment.stores.place.PlaceFailure
import app.parchment.types.DisplayChip
import app.parchment.types.Place

private val SIDE = 12.dp
private val SECTION_GAP = 12.dp
private val CONTROLS_GAP = 8.dp
private val CATEGORY_LINE = 20.dp

/** Sheet left showing below the actions at peek. */
private val PEEK_MARGIN = 12.dp

/** What the panel's controls do, supplied by the view that owns the route and the map. */
class PlacePanelActions(
    val onDirections: () -> Unit,
    val onPlanRoute: () -> Unit,
    val onEdit: (() -> Unit)?,
    val onCategory: (() -> Unit)?,
    val onChip: (DisplayChip) -> Unit,
    val onRetry: () -> Unit,
    val shareUrl: String,
    val details: DetailHandlers,
)

/**
 * The web's `PlacePanel` outside its tabs: header and actions (the peek, reported through [onPeek]), with the
 * sheet's back and close beside the category line, chips, then skeletons while loading, or the gallery, details
 * and sources.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PlacePanel(
    place: Place?,
    loading: Boolean,
    failure: PlaceFailure?,
    distanceMetres: Double?,
    metric: Boolean,
    actions: PlacePanelActions,
    onPeek: (Dp) -> Unit,
) {
    val density = LocalDensity.current
    val controls = LocalSheetControls.current
    val controlsSize = IconButtonDefaults.extraSmallContainerSize().height
    val controlsWidth = if (controls.canGoBack) controlsSize * 2 + CONTROLS_GAP else controlsSize
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(SECTION_GAP)) {
            when {
                place != null -> {
                    Column(
                        Modifier
                            .padding(horizontal = SIDE)
                            .onSizeChanged { onPeek(with(density) { it.height.toDp() } + PEEK_MARGIN) },
                        verticalArrangement = Arrangement.spacedBy(SECTION_GAP),
                    ) {
                        Box {
                            PlaceHeader(
                                place,
                                distanceMetres,
                                metric,
                                onCategoryClick = actions.onCategory,
                                trailingInset = controlsWidth + CONTROLS_GAP,
                            )
                            // Centred on the category line's 20 dp.
                            SheetControlButtons(Modifier.align(Alignment.TopEnd).offset(y = (CATEGORY_LINE - controlsSize) / 2))
                        }
                        PlaceActions(
                            canRoute = place.geometry != null,
                            shareUrl = actions.shareUrl,
                            shareTitle = place.name?.value ?: place.placeType?.value.orEmpty(),
                            onDirections = actions.onDirections,
                            onPlanRoute = actions.onPlanRoute,
                            onEdit = actions.onEdit,
                        )
                    }
                    PlaceDisplayChips(place.displayChips.orEmpty().filter { it.section == null }, actions.onChip, Modifier.padding(horizontal = SIDE))
                    if (loading) {
                        LoadingSkeleton()
                    } else {
                        PlaceGallery(galleryPhotos(place), place.name?.value.orEmpty())
                        DetailsList(place, actions.details, actions.onChip, Modifier.padding(horizontal = SIDE))
                        PlaceSources(place.sources, actions.details.openUrl, Modifier.padding(horizontal = SIDE))
                    }
                }
                loading -> LoadingSkeleton()
                else -> Unavailable(failure == PlaceFailure.Offline, actions.onRetry)
            }
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
        if (place == null) SheetControlButtons(Modifier.align(Alignment.TopEnd).padding(end = SIDE))
    }
}

@Composable
private fun SheetControlButtons(modifier: Modifier) {
    val controls = LocalSheetControls.current
    SheetActionButtons(controls.canGoBack, controls.onBack, controls.onClose, modifier)
}

@Composable
private fun LoadingSkeleton() {
    Column(verticalArrangement = Arrangement.spacedBy(SECTION_GAP)) {
        Box(Modifier.fillMaxWidth().height(192.dp).shimmer(RoundedCornerShape(8.dp)))
        Column(Modifier.padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1f, 0.92f, 0.75f).forEach { Box(Modifier.fillMaxWidth(it).height(14.dp).shimmer(RoundedCornerShape(4.dp))) }
        }
        Column(Modifier.padding(horizontal = SIDE), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.6f, 0.45f).forEach { Box(Modifier.fillMaxWidth(it).height(10.dp).shimmer(RoundedCornerShape(4.dp))) }
        }
    }
}

@Composable
private fun Unavailable(offline: Boolean, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(if (offline) R.drawable.ic_wifi_off else R.drawable.ic_location_off),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(32.dp),
        )
        Text(
            stringResource(if (offline) R.string.offline_emptyState_title else R.string.place_unavailable_title),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        Text(
            stringResource(if (offline) R.string.offline_emptyState_description else R.string.place_unavailable_description),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (offline) OutlinedButton(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) {
            Text(stringResource(R.string.offline_retry))
        }
    }
}
