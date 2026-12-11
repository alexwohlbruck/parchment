package app.parchment.components.dataexport

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.lib.AppInfo
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.identity.RecoveryWordsDialog
import app.parchment.components.identity.RecoveryWordsMode
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.TaskDialog
import app.parchment.lib.dataexport.ExportMeta
import app.parchment.lib.dataexport.ExportModule
import app.parchment.lib.dataexport.ExportPackage
import app.parchment.lib.dataexport.packageExport
import app.parchment.lib.i18n.t
import app.parchment.services.dataexport.DataExportService
import app.parchment.stores.identity.IdentityStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant

/** Lucide glyphs for each module, as the settings rows draw them. */
private val MODULE_ICONS = mapOf(
    ExportModule.Library to "LibraryBig",
    ExportModule.Routes to "Route",
    ExportModule.Vehicles to "Car",
    ExportModule.Preferences to "SlidersHorizontal",
    ExportModule.History to "History",
    ExportModule.Friends to "Users",
    ExportModule.Integrations to "Puzzle",
    ExportModule.OsmEdits to "PencilLine",
    ExportModule.Account to "CircleUserRound",
)

/**
 * `DataExportSection.vue` as a full-screen dialog: pick the modules, then save the file where the user chooses through
 * the system's document picker.
 */
@Composable
fun DataExportDialog(onDismiss: () -> Unit, privatePreview: Boolean = false) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val service = remember {
        DataExportService(
            container.api, container.authStore, container.collectionsStore, container.bookmarksStore, container.privatePointsStore,
            container.canvasesStore, container.routesStore, container.recentsStore, container.identityStore::seedForReading,
        )
    }
    var selected by remember { mutableStateOf(ExportModule.entries.toSet()) }
    var privateCounts by remember { mutableStateOf<Map<ExportModule, Int>>(emptyMap()) }
    var exporting by remember { mutableStateOf(false) }
    var askingForKey by remember { mutableStateOf(false) }
    var pending by remember { mutableStateOf<ExportPackage?>(null) }
    var notices by remember { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(Unit) {
        privateCounts = if (privatePreview) mapOf(ExportModule.Library to 3, ExportModule.Routes to 1) else service.privateCounts()
    }
    val selectedPrivate = selected.sumOf { privateCounts[it] ?: 0 }
    val needsKey = identity.status == IdentityStatus.NeedsRestore && selectedPrivate > 0
    val allSelected = selected.size == ExportModule.entries.size

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val file = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val written = runCatching { withContext(Dispatchers.IO) { write(context, uri, file.bytes) } }.isSuccess
            if (!written) snackbar.showSnackbar(resources.getString(R.string.dataExport__failed)) else notices.forEach { snackbar.showSnackbar(it) }
        }
    }

    fun download() {
        val modules = ExportModule.entries.filter { it in selected }
        if (modules.isEmpty() || exporting) return
        exporting = true
        scope.launch {
            val collected = service.collect(modules)
            exporting = false
            if (collected.failed.size == modules.size) {
                snackbar.showSnackbar(resources.getString(R.string.dataExport__failed))
                return@launch
            }
            val file = withContext(Dispatchers.Default) {
                packageExport(collected.data, ExportMeta(Instant.now().toString(), AppInfo.VERSION), collected.issues, collected.failed)
            }
            notices = buildList {
                if (collected.failed.isNotEmpty()) {
                    add(resources.t("dataExport.partial", mapOf("modules" to collected.failed.joinToString(", ") { resources.t("dataExport.modules.${it.id}.title") })))
                }
                if (collected.issues.isNotEmpty()) add(resources.t("dataExport.unreadable", mapOf("count" to collected.issues.size), collected.issues.size))
            }
            pending = file
            saver.launch(file.filename)
        }
    }

    TaskDialog(
        title = t("dataExport.title"),
        onDismiss = onDismiss,
        snackbar = snackbar,
        actions = {
            TextButton(onClick = { selected = if (allSelected) emptySet() else ExportModule.entries.toSet() }, enabled = !exporting) {
                Text(t(if (allSelected) "dataExport.selectNone" else "dataExport.selectAll"))
            }
        },
        bottomBar = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (needsKey) {
                    Text(t("dataExport.privateLocked"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
                Button(onClick = { if (needsKey) askingForKey = true else download() }, enabled = selected.isNotEmpty() && !exporting, modifier = Modifier.fillMaxWidth()) {
                    if (exporting) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(painterResource(R.drawable.ic_download), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(t("dataExport.download"), Modifier.padding(start = 8.dp))
                    }
                }
            }
        },
    ) {
        Text(t("dataExport.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 8.dp))
        SettingsSection(
            ExportModule.entries.map { module ->
                val on = module in selected
                val toggle = { selected = if (on) selected - module else selected + module }
                SettingsRow(
                    headline = t("dataExport.modules.${module.id}.title"),
                    supporting = t("dataExport.modules.${module.id}.description"),
                    leading = { LucideIcon(MODULE_ICONS.getValue(module), 24.dp) },
                    trailing = { Checkbox(checked = on, onCheckedChange = { toggle() }, enabled = !exporting) },
                    onClick = toggle.takeIf { !exporting },
                    headlineAccessory = (privateCounts[module] ?: 0).takeIf { it > 0 }?.let { count ->
                        {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Icon(painterResource(R.drawable.ic_lock), contentDescription = null, modifier = Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(t("dataExport.private", mapOf("count" to count)), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    },
                )
            },
        )
    }

    if (askingForKey) RecoveryWordsDialog(RecoveryWordsMode.Import) {
        askingForKey = false
        download()
    }
}

private fun write(context: Context, uri: Uri, bytes: ByteArray) {
    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
}
