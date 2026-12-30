package app.parchment.components.library.libraryimport

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.i18n.t
import app.parchment.lib.onboarding.OsmCallback
import app.parchment.services.library.LibraryImportService
import app.parchment.stores.integrations.IntegrationsStore
import kotlinx.coroutines.launch

/** One phrase per outcome, in the order they first appear. */
fun noteTally(outcomes: List<LibraryImportService.NoteOutcome>, t: (String, Map<String, Any?>, Int?) -> String): String =
    outcomes.groupingBy { it }.eachCount().entries.joinToString(" · ") { (outcome, count) ->
        t("libraryImport.notes.outcomes.${outcome.id}", mapOf("count" to count), count)
    }

/**
 * `ImportNotesPicker.vue`: imported places OpenStreetMap doesn't have yet, up to [LibraryImportModel.MAX_NOTES] picked to
 * leave a note asking mappers to add them. Notes are public and carry the user's OSM name, so nothing starts picked.
 */
@Composable
fun ImportNotesPicker(
    places: List<LibraryImportModel.UnmappedPlace>,
    outcomes: List<LibraryImportService.NoteOutcome>?,
    busy: Boolean,
    onSubmit: (List<LibraryImportModel.UnmappedPlace>) -> Unit,
) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val service = container.osmConnect
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    val records by container.integrationsStore.records.collectAsStateWithLifecycle()
    val callback by service.callbacks.collectAsStateWithLifecycle()
    val connected = IntegrationsStore.osmDisplayName(records) != null
    var picked by remember { mutableStateOf<Set<String>>(emptySet()) }
    val full = picked.size >= LibraryImportModel.MAX_NOTES

    LaunchedEffect(callback) {
        if (callback == OsmCallback.Connected) {
            service.callbacks.value = null
            service.refresh(server)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Text(t("libraryImport.notes.title", mapOf("count" to places.size), places.size), style = MaterialTheme.typography.titleSmall)
            if (outcomes == null) {
                Text(t("libraryImport.notes.description", mapOf("max" to LibraryImportModel.MAX_NOTES)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        when {
            outcomes != null -> Text(noteTally(outcomes) { key, args, count -> resources.t(key, args, count) }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(horizontal = 16.dp))
            !connected -> FilledTonalButton(
                onClick = { scope.launch { runCatching { service.authorizeUrl(server) }.getOrNull()?.let { openInAppBrowser(context, it) } } },
                enabled = service.isOffered(server),
                modifier = Modifier.padding(horizontal = 16.dp),
            ) { Text(t("libraryImport.notes.connect")) }
            else -> {
                SettingsSection(
                    places.map { place ->
                        val on = place.key in picked
                        val toggle = { if (on) picked = picked - place.key else if (!full) picked = picked + place.key }
                        SettingsRow(
                            headline = place.name,
                            trailing = { Checkbox(checked = on, onCheckedChange = { toggle() }, enabled = on || !full) },
                            onClick = toggle.takeIf { on || !full },
                        )
                    },
                )
                FilledTonalButton(onClick = { onSubmit(places.filter { it.key in picked }) }, enabled = picked.isNotEmpty() && !busy, modifier = Modifier.padding(horizontal = 16.dp)) {
                    if (busy) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(t("libraryImport.notes.submit", mapOf("count" to picked.size), picked.size))
                }
            }
        }
    }
}
