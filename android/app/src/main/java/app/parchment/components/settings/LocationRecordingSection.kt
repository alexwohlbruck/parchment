package app.parchment.components.settings

import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.location.openAppSettings
import app.parchment.components.location.rememberBackgroundLocationFlow
import app.parchment.components.friends.sharingUse
import app.parchment.components.ui.t
import app.parchment.lib.locationhistory.BackgroundReason
import app.parchment.lib.locationhistory.RecordingMode
import app.parchment.stores.locationhistory.RecordingStatus
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * Settings → Behavior → Location history (18d), as Google Maps' Timeline settings: the switch with its status, detail
 * and pause while on, what's waiting to upload, background location, the tracker, and the privacy promise under it all.
 */
@Composable
fun LocationRecordingSection(flash: Boolean, onConnect: () -> Unit) {
    val container = LocalAppContainer.current
    val store = container.locationRecordingStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by store.settings.collectAsStateWithLifecycle()
    val waiting by store.waiting.collectAsStateWithLifecycle()
    val permission by store.permission.collectAsStateWithLifecycle()
    val saving by store.savingBattery.collectAsStateWithLifecycle()
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    val flow = rememberBackgroundLocationFlow()
    val sharing = sharingUse()
    var choosingMode by remember { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    LifecycleResumeEffect(store) {
        store.reapply()
        onPauseOrDispose {}
    }

    val status = remember(settings, permission, saving, records) { store.status() }
    val hasTracker = store.hasTracker
    val rows = buildList {
        add(
            SettingsRow(
                headline = t("locationRecording.title"),
                supporting = statusLine(status),
                leading = { SettingsIcon(painterResource(R.drawable.ic_history)) },
                trailing = { Switch(checked = settings.enabled && hasTracker, onCheckedChange = null, enabled = hasTracker) },
                onClick = if (!hasTracker) null else {
                    {
                        if (settings.enabled) store.turnOff() else flow.start(BackgroundReason.Recording, store::turnOn)
                    }
                },
            ),
        )
        when {
            !hasTracker -> add(linkRow(t("timeline.noIntegration.configure"), R.drawable.ic_link, onConnect))
            status == RecordingStatus.NeedsAlways || status == RecordingStatus.NeedsPrecise ->
                add(linkRow(t("backgroundLocation.settings.open"), R.drawable.ic_settings) { openAppSettings(context) })
        }
        if (settings.enabled && hasTracker) {
            val mode = RecordingMode.of(settings.mode)
            add(
                SettingsRow(
                    headline = t("locationRecording.detail.title"),
                    supporting = t(if (mode == RecordingMode.Routes) "locationRecording.detail.routes" else "locationRecording.detail.places"),
                    leading = { SettingsIcon(painterResource(R.drawable.ic_tune)) },
                    onClick = { choosingMode = true },
                ),
            )
            add(pauseRow(settings.isPaused(Instant.now()), onPause = store::pause, onResume = store::resume))
        }
        if (waiting > 0) {
            add(
                SettingsRow(
                    headline = t("locationRecording.queue.title"),
                    supporting = t("locationRecording.queue.count", mapOf("n" to waiting), count = waiting),
                    leading = { SettingsIcon(painterResource(R.drawable.ic_cloud)) },
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { scope.launch { store.uploadNow() } }) { Text(t("locationRecording.queue.upload")) }
                            QueueMenu { confirmingDelete = true }
                        }
                    },
                ),
            )
        }
        if (settings.enabled || hasTracker || sharing != null) {
            val state = when {
                container.locationRecorder.backgroundGranted() -> "backgroundLocation.state.always"
                container.locationRecorder.missingPermission() == app.parchment.lib.locationhistory.BackgroundOutcome.Denied -> "backgroundLocation.state.off"
                else -> "backgroundLocation.state.whileUsing"
            }
            val uses = listOfNotNull(t("backgroundLocation.uses.recording").takeIf { settings.enabled }, sharing)
            val usedBy = if (uses.isEmpty()) null else t("backgroundLocation.usedBy", mapOf("uses" to uses.joinToString(", ")))
            add(
                SettingsRow(
                    headline = t("backgroundLocation.title"),
                    supporting = listOfNotNull(t(state), usedBy).joinToString(" · "),
                    leading = { SettingsIcon(painterResource(R.drawable.ic_location_on)) },
                    trailing = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                    onClick = { openAppSettings(context) },
                ),
            )
        }
        store.trackerUrl?.let { url ->
            add(
                SettingsRow(
                    headline = t("locationRecording.openTracker"),
                    supporting = Uri.parse(url).host ?: url,
                    leading = { SettingsIcon(painterResource(R.drawable.ic_public)) },
                    trailing = { Icon(painterResource(R.drawable.ic_open_in_new), contentDescription = null) },
                    onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) },
                ),
            )
        }
    }
    SettingsSection(rows, title = t("locationRecording.sectionTitle"), footer = t("locationRecording.privacy"), flash = flash)

    if (choosingMode) ModeDialog(RecordingMode.of(settings.mode), onPick = { store.setMode(it); choosingMode = false }) { choosingMode = false }
    if (confirmingDelete) {
        AlertDialog(
            onDismissRequest = { confirmingDelete = false },
            text = { Text(t("locationRecording.queue.deleteConfirm", mapOf("n" to waiting), count = waiting)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmingDelete = false
                    scope.launch { store.deleteWaiting() }
                }) { Text(t("locationRecording.queue.delete"), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmingDelete = false }) { Text(t("general.cancel")) } },
        )
    }
}

@Composable
private fun statusLine(status: RecordingStatus): String {
    val context = LocalContext.current
    return when (status) {
        RecordingStatus.Off -> t("locationRecording.descriptionOff")
        RecordingStatus.NeedsTracker -> t("locationRecording.status.needsTracker")
        RecordingStatus.NeedsAlways -> t("locationRecording.status.needsAlways")
        RecordingStatus.NeedsPrecise -> t("locationRecording.status.needsPrecise")
        RecordingStatus.TrackerRefused -> t("locationRecording.status.trackerRefused")
        RecordingStatus.NeedsHttps -> t("locationRecording.status.needsHttps")
        RecordingStatus.SavingBattery -> t("locationRecording.status.savingBattery")
        is RecordingStatus.Paused -> status.until?.let {
            t("locationRecording.pausedUntil", mapOf("time" to DateFormat.getTimeFormat(context).format(java.util.Date.from(it))))
        } ?: t("locationRecording.pausedIndefinitely")
        is RecordingStatus.Saved -> t(
            "locationRecording.status.lastSaved",
            mapOf("time" to DateUtils.getRelativeTimeSpanString(status.at.toEpochMilli(), System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()),
        )
        RecordingStatus.Recording -> t("locationRecording.status.recording")
    }
}

private fun linkRow(headline: String, icon: Int, onClick: () -> Unit) = SettingsRow(
    headline = headline,
    leading = { SettingsIcon(painterResource(icon)) },
    trailing = { Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null) },
    onClick = onClick,
)

@Composable
private fun pauseRow(paused: Boolean, onPause: (Instant?) -> Unit, onResume: () -> Unit): SettingsRow {
    var open by remember { mutableStateOf(false) }
    if (paused) {
        return SettingsRow(headline = t("locationRecording.resume"), leading = { SettingsIcon(painterResource(R.drawable.ic_refresh)) }, onClick = onResume)
    }
    val options = listOf(
        "locationRecording.pauseFor.1h" to { Instant.now().plusSeconds(3_600) },
        "locationRecording.pauseFor.tomorrow" to { LocalDate.now().plusDays(1).atTime(LocalTime.of(9, 0)).atZone(ZoneId.systemDefault()).toInstant() },
        "locationRecording.pauseFor.untilResumed" to { null },
    )
    val labels = options.map { t(it.first) }
    return SettingsRow(
        headline = t("locationRecording.pause"),
        leading = { SettingsIcon(painterResource(R.drawable.ic_schedule)) },
        onClick = { open = true },
        trailing = {
            Box {
                DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                    options.forEachIndexed { i, (_, until) ->
                        DropdownMenuItem(text = { Text(labels[i]) }, onClick = {
                            open = false
                            onPause(until())
                        })
                    }
                }
            }
        },
    )
}

@Composable
private fun QueueMenu(onDelete: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(t("locationRecording.queue.delete"), color = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    onDelete()
                },
            )
        }
    }
}

/** Detail as a single-choice dialog of radio rows, each with its battery cost in plain words. */
@Composable
private fun ModeDialog(selected: RecordingMode, onPick: (RecordingMode) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("locationRecording.detail.title")) },
        text = {
            Column {
                RecordingMode.entries.forEach { mode ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp).selectable(mode == selected, role = Role.RadioButton) { onPick(mode) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == selected, onClick = null)
                        Column(Modifier.padding(start = 16.dp)) {
                            Text(t("locationRecording.detail.${mode.id}"), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                t(if (mode == RecordingMode.Routes) "locationRecording.detail.routesHint" else "locationRecording.detail.placesHint"),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
    )
}
