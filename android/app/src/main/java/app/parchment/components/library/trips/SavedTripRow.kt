package app.parchment.components.library.trips

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.directions.formatTimeRange
import app.parchment.lib.color.ThemeColor
import app.parchment.types.SavedTrip
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.launch

/** `SavedTripCard` as a compact two-line row: the trip's day and times, or why it can't be read. Leg chips are 14b's. */
@Composable
fun SavedTripRow(trip: SavedTrip, onOpen: (() -> Unit)?, modifier: Modifier = Modifier) {
    val store = LocalAppContainer.current.savedTripsStore
    val context = LocalContext.current
    val body = trip.body
    val whenText = if (body == null) t("library.trips.unreadable") else {
        val locale = Locale.getDefault()
        val start = Instant.parse(body.startTime)
        val day = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "EEEMMMd"), locale).format(start.atZone(ZoneId.systemDefault()))
        "$day · ${formatTimeRange(start, Instant.parse(body.endTime), DateFormat.is24HourFormat(context))}"
    }
    CompactListRow(
        modifier = modifier,
        onClick = onOpen,
        leading = { ItemIcon("Route", color = ThemeColor.Cobalt) },
        headline = { Text(store.displayName(trip), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supporting = { Text(whenText, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum")) },
        trailing = { SavedTripMenu(trip) },
    )
}

/** Rename, Archive or Unarchive, and Delete after asking. Share is Directions'. */
@Composable
private fun SavedTripMenu(trip: SavedTrip) {
    val store = LocalAppContainer.current.savedTripsStore
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(painterResource(R.drawable.ic_more_vert), contentDescription = t("general.more")) }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(t("library.trips.rename")) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = {
                    open = false
                    renaming = true
                },
            )
            val archived = trip.archivedAt != null
            DropdownMenuItem(
                text = { Text(t(if (archived) "general.unarchive" else "general.archive")) },
                leadingIcon = { LucideIcon(if (archived) "ArchiveRestore" else "Archive", 20.dp, tint = LocalContentColor.current) },
                onClick = {
                    open = false
                    scope.launch { store.setArchived(trip.id, !archived) }
                },
            )
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(t("general.delete"), color = MaterialTheme.colorScheme.error) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_delete), contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                onClick = {
                    open = false
                    confirmDelete = true
                },
            )
        }
    }
    if (renaming) RenameDialog(store.displayName(trip), onDismiss = { renaming = false }) { name -> scope.launch { store.rename(trip.id, name) } }
    if (confirmDelete) {
        ConfirmDialog(
            title = t("library.dialog.deleteTrip.title", mapOf("name" to store.displayName(trip))),
            text = t("library.dialog.deleteTrip.description"),
            confirmLabel = t("general.delete"),
            onConfirm = { scope.launch { store.delete(trip.id) } },
            onDismiss = { confirmDelete = false },
            destructive = true,
        )
    }
}

/** The web's prompt: titled Rename, holding the current name selected, with Save. */
@Composable
private fun RenameDialog(current: String, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(current, TextRange(0, current.length))) }
    val save = {
        val name = value.text.trim()
        if (name.isNotEmpty()) onSave(name)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("library.trips.rename")) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        },
        confirmButton = { TextButton(onClick = save, enabled = value.text.isNotBlank()) { Text(t("general.save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
    )
}
