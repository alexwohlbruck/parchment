package app.parchment.components.library.routes

import androidx.compose.runtime.collectAsState
import android.content.Context
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.geofile.GeoImportError
import app.parchment.lib.geofile.baseName
import app.parchment.lib.library.ImportedTrack
import app.parchment.lib.library.trackFromCollection
import app.parchment.lib.library.trackWaypoints
import app.parchment.services.library.readGeoFile
import app.parchment.types.SavedRoute
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** The builder's save dialog: a name, a description, and for a new route whether it's private. */
@Composable
fun RouteSaveDialog(onDismiss: () -> Unit, onSaved: (SavedRoute) -> Unit) {
    val store = LocalAppContainer.current.routeBuilderStore
    val editing = store.state.collectAsState().value.editingRouteId != null
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(store.suggestedName()) }
    var description by remember { mutableStateOf("") }
    var private by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t(if (editing) "library.routeBuilder.save.changes" else "library.routeBuilder.save.route")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(t("library.routeBuilder.save.description"), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(name, { name = it }, placeholder = { Text(t("library.routeBuilder.save.namePlaceholder")) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth())
                OutlinedTextField(description, { description = it }, placeholder = { Text(t("library.routeBuilder.save.descriptionPlaceholder")) },
                    minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
                if (!editing) {
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Switch) { private = !private }, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(t("library.routeBuilder.save.private"), style = MaterialTheme.typography.bodyLarge)
                            Text(t("library.routeBuilder.save.privateHint"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(private, null)
                    }
                }
                if (failed) Text(t("library.routeBuilder.errors.saveFailed"), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank() && !saving,
                onClick = {
                    saving = true
                    failed = false
                    scope.launch {
                        try {
                            onSaved(store.save(name.trim(), description.trim().ifEmpty { null }, private))
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failed = true
                        } finally {
                            saving = false
                        }
                    }
                },
            ) { Text(t("general.save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(t("general.cancel")) } },
    )
}

/** `RouteImportDialog.vue`: whether to keep the picked file's track as drawn or redraw it along roads. */
@Composable
fun RouteImportDialog(track: ImportedTrack, onDismiss: () -> Unit, onOpen: () -> Unit) {
    val store = LocalAppContainer.current.routeBuilderStore
    var followRoads by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(t("library.routeImport.title", mapOf("name" to track.name))) },
        text = {
            Column(Modifier.selectableGroup()) {
                Text(t("library.routeImport.description"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
                listOf(false to ("library.routeImport.keepTrack" to "Spline"), true to ("library.routeImport.followRoads" to "Route")).forEach { (value, copy) ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.RadioButton) { followRoads = value },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(followRoads == value, null)
                        LucideIcon(copy.second, 18.dp, tint = LocalContentColor.current)
                        Text(t(copy.first), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                store.pendingImport = track.name to trackWaypoints(track, followRoads)
                onOpen()
            }) { Text(t("library.routeImport.open")) }
        },
    )
}

/** The track in a picked file, or the key saying why there isn't one (`readRouteFile`). */
suspend fun readRouteFile(context: Context, uri: Uri): Result<ImportedTrack> = try {
    val result = readGeoFile(context, uri)
    trackFromCollection(result.collection, baseName(result.filename))?.let { Result.success(it) }
        ?: Result.failure(RouteImportFailure("library.routeImport.noTrack"))
} catch (e: CancellationException) {
    throw e
} catch (e: GeoImportError) {
    Result.failure(RouteImportFailure("library.routeImport.unreadable"))
} catch (e: Exception) {
    Result.failure(RouteImportFailure("library.routeImport.failed"))
}

class RouteImportFailure(val key: String) : Exception(key)
