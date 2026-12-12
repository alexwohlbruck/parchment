package app.parchment.components.offline

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.t
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.offline.formatBytes
import app.parchment.types.OfflineRegion
import app.parchment.types.OfflineRegionStatus
import java.time.Instant
import java.time.ZoneId

/** What a row asks of its page: opening, the area's actions, and the prompts and pickers the page owns. */
class RegionRowActions(
    val open: (OfflineRegion) -> Unit,
    val pause: (OfflineRegion) -> Unit,
    val resume: (OfflineRegion) -> Unit,
    val update: (OfflineRegion) -> Unit,
    val keep: (OfflineRegion, String?) -> Unit,
    val pickDate: (OfflineRegion) -> Unit,
    val rename: (OfflineRegion) -> Unit,
    val delete: (OfflineRegion) -> Unit,
    val press: (String?) -> Unit,
)

/** `RegionRow.vue`: an area's name, its status line and progress, with Pause or Resume and the More menu. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RegionRow(region: OfflineRegion, percent: Int, actions: RegionRowActions) {
    val inProgress = region.status == OfflineRegionStatus.Downloading || region.status == OfflineRegionStatus.Paused
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    LaunchedEffect(pressed) { actions.press(region.id.takeIf { pressed }) }
    CompactListRow(
        modifier = Modifier.clickable(interactionSource = interactions, indication = ripple()) { actions.open(region) },
        leading = { ItemIcon("Map", color = ThemeColor.Cobalt, size = ItemIconSize.Sm) },
        headline = { Text(region.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = {
            Column {
                Text(
                    detail(region, percent),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (region.status == OfflineRegionStatus.Failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (inProgress) {
                    val progress = { percent / 100f }
                    val bar = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)
                    if (region.status == OfflineRegionStatus.Downloading) {
                        LinearWavyProgressIndicator(progress = progress, modifier = bar)
                    } else {
                        LinearProgressIndicator(
                            progress = progress,
                            modifier = bar,
                            color = MaterialTheme.colorScheme.outline,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        )
                    }
                }
            }
        },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when (region.status) {
                    OfflineRegionStatus.Downloading -> Control(R.drawable.ic_pause, t("offlineMaps.actions.pause")) { actions.pause(region) }
                    OfflineRegionStatus.Paused -> Control(R.drawable.ic_play_arrow, t("offlineMaps.actions.resume")) { actions.resume(region) }
                    OfflineRegionStatus.Failed -> Control(R.drawable.ic_refresh, t("offlineMaps.actions.resume")) { actions.resume(region) }
                    OfflineRegionStatus.Ready -> Unit
                }
                RegionMenu(region, actions)
            }
        },
    )
}

@Composable
private fun Control(icon: Int, label: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(painterResource(icon), contentDescription = label) }
}

@Composable
private fun RegionMenu(region: OfflineRegion, actions: RegionRowActions) {
    var open by remember { mutableStateOf(false) }
    var keeping by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open && !keeping, onDismissRequest = { open = false }) {
            fun close() {
                open = false
            }
            MenuItem(R.drawable.ic_crop_free, t("offlineMaps.actions.edit")) { close(); actions.open(region) }
            MenuItem(R.drawable.ic_refresh, t("offlineMaps.actions.update"), enabled = region.status != OfflineRegionStatus.Downloading) { close(); actions.update(region) }
            MenuItem(R.drawable.ic_event_upcoming, t("offlineMaps.actions.keep")) { keeping = true }
            MenuItem(R.drawable.ic_edit, t("offlineMaps.actions.rename")) { close(); actions.rename(region) }
            HorizontalDivider()
            MenuItem(R.drawable.ic_delete, t("general.delete"), destructive = true) { close(); actions.delete(region) }
        }
        DropdownMenu(expanded = open && keeping, onDismissRequest = { keeping = false; open = false }) {
            KeepUntilMenuItems(
                selection = region.keepUntil,
                choose = { day ->
                    keeping = false
                    open = false
                    actions.keep(region, day)
                },
                pickDate = {
                    keeping = false
                    open = false
                    actions.pickDate(region)
                },
            )
        }
    }
}

@Composable
private fun MenuItem(icon: Int, label: String, enabled: Boolean = true, destructive: Boolean = false, onClick: () -> Unit) {
    val color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    DropdownMenuItem(
        text = { Text(label, color = if (enabled) color else color.copy(alpha = 0.38f)) },
        leadingIcon = { Icon(painterResource(icon), contentDescription = null, tint = if (destructive) color else MaterialTheme.colorScheme.onSurfaceVariant) },
        enabled = enabled,
        onClick = onClick,
    )
}

@Composable
private fun detail(region: OfflineRegion, percent: Int): String = when (region.status) {
    OfflineRegionStatus.Downloading -> t("offlineMaps.region.saving", mapOf("percent" to percent))
    OfflineRegionStatus.Paused -> t("offlineMaps.region.paused", mapOf("percent" to percent))
    OfflineRegionStatus.Failed -> t("offlineMaps.region.failed", mapOf("count" to region.failed), count = region.failed)
    OfflineRegionStatus.Ready -> {
        val size = formatBytes(region.bytes.toDouble())
        val keepUntil = region.keepUntil
        val timetableUntil = region.timetableUntil
        when {
            keepUntil != null -> t("offlineMaps.region.keepUntil", mapOf("size" to size, "date" to KeepUntilLabel.short(keepUntil)))
            timetableUntil != null -> t("offlineMaps.region.readyTransit", mapOf("size" to size, "date" to KeepUntilLabel.short(timetableUntil)))
            else -> {
                val updated = runCatching { KeepUntilLabel.short(Instant.parse(region.updatedAt).atZone(ZoneId.systemDefault()).toLocalDate()) }.getOrDefault("")
                t("offlineMaps.region.ready", mapOf("size" to size, "date" to updated))
            }
        }
    }
}
