package app.parchment.components.library.libraryimport

import app.parchment.components.ui.groupedContainer
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.collections.PrivacyTile
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.TaskDialog
import app.parchment.lib.i18n.t
import app.parchment.lib.libraryimport.ImportList
import app.parchment.lib.libraryimport.LatLng
import app.parchment.services.library.LibraryImportService
import app.parchment.stores.identity.IdentityStatus
import app.parchment.types.CollectionScheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val TAKEOUT_URL = "https://takeout.google.com/settings/takeout/custom/local_actions,save"
private val GOOGLE_BLUE = Color(0xFF4285F4)

/** The headline of the done step. */
fun importHeadline(result: LibraryImportModel.Result, t: (String, Map<String, Any?>, Int?) -> String): String {
    val imported = result.places + result.frequents
    if (imported > 0) return t("libraryImport.done.places", mapOf("count" to imported), imported)
    return t(if (result.alreadySaved > 0) "libraryImport.done.nothingNew" else "libraryImport.done.none", emptyMap(), null)
}

/** The done step's second line, or null with nothing to add. */
fun importDetails(result: LibraryImportModel.Result, t: (String, Map<String, Any?>, Int?) -> String): String? =
    listOf("lists" to result.lists, "frequents" to result.frequents, "alreadySaved" to result.alreadySaved, "notFound" to result.notFound)
        .filter { it.second > 0 }
        .joinToString(" · ") { (key, count) -> t("libraryImport.done.$key", mapOf("count" to count), count) }
        .ifEmpty { null }

/**
 * `LibraryImportSection.vue` as a full-screen dialog: a Takeout file or an Apple Maps guide link, then which lists to
 * keep, then what was saved.
 */
@Composable
fun LibraryImportDialog(onDismiss: () -> Unit, preview: String? = null) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val model = remember {
        LibraryImportModel(
            LibraryImportService(container.api),
            LibraryImportWriter(container.authStore, container.collectionsStore, container.bookmarksStore, container.privatePointsStore, container.savedPlaces) {
                container.categoryPaletteStore.palette.value
            },
            listNames = { list ->
                when {
                    list.kind == ImportList.Kind.Starred -> resources.t("libraryImport.starred")
                    list.name.isEmpty() -> resources.t("libraryImport.guide")
                    else -> list.name
                }
            },
            mapCenter = { container.mapStore.persistedCamera?.let { LatLng(it.lat, it.lng) } ?: LatLng(0.0, 0.0) },
        )
    }
    LaunchedEffect(preview) { preview?.let { model.applyPreview(it) } }
    var guideLink by rememberSaveable { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val picked = withContext(Dispatchers.IO) { uris.mapNotNull { read(context, it) } }
            model.importGoogleTakeout(picked)
        }
    }
    fun importGuide() {
        val link = guideLink.trim().ifEmpty { return }
        scope.launch { model.importAppleGuide(link) }
    }

    TaskDialog(
        title = t("libraryImport.title"),
        onDismiss = onDismiss,
        bottomBar = when (model.step) {
            LibraryImportModel.Step.Review -> ({
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = model::reset) { Text(t("libraryImport.review.cancel")) }
                    Button(onClick = { scope.launch { model.save() } }, enabled = model.canSave) { Text(t("libraryImport.review.save")) }
                }
            })
            LibraryImportModel.Step.Done -> ({
                Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                    FilledTonalButton(onClick = model::reset) { Text(t("libraryImport.done.again")) }
                }
            })
            else -> null
        },
    ) {
        when (model.step) {
            LibraryImportModel.Step.Pick -> {
                SourceCard(painterResource(R.drawable.ic_brand_googlemaps), GOOGLE_BLUE, t("libraryImport.google.title")) {
                    val steps = t("libraryImport.google.steps", mapOf("takeout" to "\u0000"))
                    val linkStyle = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
                    Text(
                        buildAnnotatedString {
                            append(steps.substringBefore('\u0000'))
                            withLink(LinkAnnotation.Url(TAKEOUT_URL, linkStyle)) { append(t("libraryImport.google.takeout")) }
                            append(steps.substringAfter('\u0000', ""))
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = { picker.launch(arrayOf("application/zip", "text/csv", "text/comma-separated-values", "application/json", "application/octet-stream")) }) {
                        Icon(painterResource(R.drawable.ic_upload), contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(t("libraryImport.google.choose"), Modifier.padding(start = 8.dp))
                    }
                }
                SourceCard(painterResource(R.drawable.ic_brand_apple), MaterialTheme.colorScheme.onSurface, t("libraryImport.apple.title")) {
                    Text(t("libraryImport.apple.steps"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = guideLink,
                            onValueChange = { guideLink = it },
                            placeholder = { Text(t("libraryImport.apple.placeholder")) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(onGo = { importGuide() }),
                            modifier = Modifier.weight(1f),
                        )
                        FilledTonalButton(onClick = ::importGuide, enabled = guideLink.isNotBlank()) { Text(t("libraryImport.apple.import")) }
                    }
                }
                model.failure?.let { FailureText(it) }
            }
            LibraryImportModel.Step.Reading, LibraryImportModel.Step.Saving -> Column(
                Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val progress = model.progress
                if (progress.total > 0) {
                    LinearProgressIndicator(progress = { progress.done.toFloat() / progress.total }, modifier = Modifier.fillMaxWidth())
                    val key = if (model.step == LibraryImportModel.Step.Reading) "libraryImport.finding" else "libraryImport.saving"
                    Text(t(key, mapOf("done" to progress.done, "total" to progress.total)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(t("libraryImport.reading"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            LibraryImportModel.Step.Review -> {
                SettingsSection(
                    model.lists.map { list ->
                        val counts = model.counts(list)
                        val found = counts.total - counts.missing
                        val on = list.key in model.selectedLists
                        val toggle = { model.selectedLists = if (on) model.selectedLists - list.key else model.selectedLists + list.key }
                        SettingsRow(
                            headline = model.listName(list),
                            supporting = listOfNotNull(
                                resources.t("libraryImport.review.places", mapOf("count" to found), found),
                                counts.missing.takeIf { it > 0 }?.let { resources.t("libraryImport.review.missing", mapOf("count" to it), it) },
                            ).joinToString(" · "),
                            trailing = { Checkbox(checked = on, onCheckedChange = { toggle() }) },
                            onClick = toggle,
                        )
                    },
                )
                val notes = listOfNotNull(
                    model.labeled.takeIf { it.isNotEmpty() }?.let { t("libraryImport.review.frequents", mapOf("names" to it.joinToString(", ") { e -> e.name })) },
                    model.selectedGuessed.takeIf { it > 0 }?.let { t("libraryImport.review.guessed", mapOf("count" to it), it) },
                )
                notes.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp)) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PrivacyTile(CollectionScheme.SERVER_KEY, "Globe", model.scheme, enabled = true, Modifier.weight(1f)) { model.scheme = it }
                    PrivacyTile(CollectionScheme.USER_E2EE, "Lock", model.scheme, enabled = identity.status == IdentityStatus.Ready, Modifier.weight(1f)) { model.scheme = it }
                }
            }
            LibraryImportModel.Step.Done -> model.result?.let { result ->
                val translate = { key: String, args: Map<String, Any?>, count: Int? -> resources.t(key, args, count) }
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(importHeadline(result, translate), style = MaterialTheme.typography.titleMedium)
                        importDetails(result, translate)?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        model.failure?.let { FailureText(it) }
                    }
                }
                if (model.unmapped.isNotEmpty()) {
                    ImportNotesPicker(model.unmapped, model.noteOutcomes, model.notingPlaces) { picked -> scope.launch { model.leaveNotes(picked) } }
                }
            }
        }
    }
}

@Composable
private fun SourceCard(icon: androidx.compose.ui.graphics.painter.Painter, tint: Color, title: String, content: @Composable () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(24.dp))
                Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            content()
        }
    }
}

@Composable
private fun FailureText(failure: LibraryImportModel.Failure) {
    Text(t("libraryImport.failures.${failure.id}"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 8.dp))
}

/** A picked file's name and bytes; null when it can't be read. */
private fun read(context: Context, uri: Uri): Pair<String, ByteArray>? = runCatching {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    } ?: uri.lastPathSegment ?: "import"
    val bytes = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
    name to bytes
}.getOrNull()
