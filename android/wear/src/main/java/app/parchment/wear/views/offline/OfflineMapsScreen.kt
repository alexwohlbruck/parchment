package app.parchment.wear.views.offline

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwipeToReveal
import androidx.wear.compose.material3.SwipeToRevealDefaults
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.rememberRevealState
import app.parchment.lib.offline.formatBytes
import app.parchment.wear.R
import app.parchment.wear.components.Header
import app.parchment.wear.components.ListText
import app.parchment.wear.components.t
import app.parchment.wear.lib.offline.AreaStatus
import app.parchment.wear.lib.offline.OFFLINE_CAP_BYTES
import app.parchment.wear.lib.offline.OfflineArea
import app.parchment.wear.lib.offline.areaStatus

/**
 * Offline maps on the watch (31l): each saved area with its state, swipe to delete, and the storage used as the
 * footer. Tapping an area opens the map on it.
 */
@Composable
fun OfflineMapsScreen(
    areas: List<OfflineArea>,
    unmetered: Boolean,
    charging: Boolean,
    needsCharging: Boolean,
    open: (OfflineArea) -> Unit,
    delete: (OfflineArea) -> Unit,
) {
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item { Header(stringResource(R.string.watch__offline__title), spec) }
            if (areas.isEmpty()) item { ListText(stringResource(R.string.watch__offline__none), spec, small = true) }
            areas.forEach { area ->
                item(key = area.id) { AreaRow(area, statusText(areaStatus(area, unmetered, charging, needsCharging), area), spec, { open(area) }) { delete(area) } }
            }
            if (areas.isNotEmpty()) {
                item {
                    val used = areas.sumOf { it.bytes }
                    ListText(t(R.string.watch__offline__storage, "used" to formatBytes(used.toDouble()), "total" to formatBytes(OFFLINE_CAP_BYTES.toDouble())), spec, small = true)
                }
            }
        }
    }
}

@Composable
private fun statusText(status: AreaStatus, area: OfflineArea): String = when (status) {
    AreaStatus.Ready -> listOf(stringResource(R.string.watch__offline__ready), formatBytes(area.bytes.toDouble())).joinToString(" · ")
    AreaStatus.WaitingWifi -> stringResource(R.string.watch__offline__waitingWifi)
    AreaStatus.WaitingCharge -> stringResource(R.string.watch__offline__waitingCharge)
    is AreaStatus.Downloading -> t(R.string.watch__offline__downloading, "percent" to "${status.percent}%")
    AreaStatus.Failed -> stringResource(R.string.watch__offline__failed)
}

@Composable
private fun TransformingLazyColumnItemScope.AreaRow(area: OfflineArea, status: String, spec: TransformationSpec, onClick: () -> Unit, onDelete: () -> Unit) {
    val reveal = rememberRevealState()
    SwipeToReveal(
        primaryAction = {
            PrimaryActionButton(
                onClick = onDelete,
                icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                text = { Text(stringResource(R.string.general__delete)) },
            )
        },
        onSwipePrimaryAction = onDelete,
        modifier = Modifier.transformedHeight(this, spec),
        revealState = reveal,
        gestureInclusion = SwipeToRevealDefaults.gestureInclusion(reveal),
    ) {
        Button(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.filledTonalButtonColors(),
            transformation = SurfaceTransformation(spec),
            secondaryLabel = { Text(status, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            label = { Text(area.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        )
    }
}
