package app.parchment.views.library.layers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.focus.onFocusChanged
import app.parchment.components.sheet.SheetHeader
import app.parchment.views.map.LocalSheetRaise
import app.parchment.components.library.collections.IconChoice
import app.parchment.components.library.collections.IconPicker
import app.parchment.components.library.layers.editor.JsonField
import app.parchment.components.library.layers.editor.LayerOptionsForm
import app.parchment.components.library.layers.editor.LayerSourceForm
import app.parchment.components.library.layers.editor.LayerStyleForm
import app.parchment.components.library.layers.editor.StyleImportDialog
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.CanvasStyleLayer
import app.parchment.lib.canvas.newCanvasId
import app.parchment.lib.layers.LAYER_TYPE_IMAGERY
import app.parchment.stores.library.BodySave
import app.parchment.lib.layers.LayerDraft
import app.parchment.lib.layers.UserLayer
import app.parchment.lib.layers.candidateToDraft
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

private enum class EditorTab(val key: String) { Source("source"), Style("style"), Options("options") }

private val rowJson = Json { encodeDefaults = true }

/** `LayerEditor.vue`: a custom layer made or edited in the sheet, drawn on the map while you work. Nothing is written until Save. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerEditor(route: Route) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val preview = container.layerPreviewStore
    val scope = rememberCoroutineScope()
    val id = (route as? Route.LayerEditor)?.id
    // The canvas the layer is designed for, instead of the library.
    val canvasId = (route as? Route.LayerEditor)?.canvas ?: (route as? Route.LayerEditorNew)?.canvas
    // Opened from the satellite imagery page to add a source to the stack.
    val startsAsImagery = (route as? Route.LayerEditorNew)?.imagery == true
    val userLayers by container.layersStore.userLayersFlow.collectAsStateWithLifecycle()
    val canvases by container.canvasesStore.canvases.collectAsStateWithLifecycle()
    val existing: UserLayer? = if (canvasId == null) id?.let { i -> userLayers.firstOrNull { it.id == i } } else null
    val canvasLayer = canvasId?.let { c -> id?.let { CanvasStyleLayer.find(it, canvases.firstOrNull { it.id == c }?.body) } }
    val editing = existing != null || canvasLayer != null
    var draft by remember { mutableStateOf(LayerDraft.new()) }
    var pristine by remember { mutableStateOf(LayerDraft.new()) }
    var loaded by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableStateOf(EditorTab.Source) }
    var previewing by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var pickingIcon by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val previewError by preview.error.collectAsStateWithLifecycle()

    val loadKey = existing?.id ?: canvasLayer?.let { id } ?: "new"
    LaunchedEffect(loadKey) {
        if (loaded == loadKey) return@LaunchedEffect
        loaded = loadKey
        draft = existing?.let { LayerDraft.fromLayer(rowJson.encodeToJsonElement(UserLayer.serializer(), it).jsonObject) }
            ?: canvasLayer?.let(LayerDraft::fromLayer)
            ?: LayerDraft.new().let { if (startsAsImagery) it.copy(type = LAYER_TYPE_IMAGERY) else it }
        pristine = draft
    }
    LaunchedEffect(draft, previewing) {
        delay(300)
        preview.show(draft.takeIf { previewing }, hiding = existing?.id)
    }
    DisposableEffect(Unit) { onDispose { preview.clear() } }
    val dirty = draft != pristine
    BackHandler(enabled = dirty) { confirmDiscard = true }

    fun save() {
        message = null
        draft.issues().firstOrNull()?.let { issue ->
            tab = if (issue.onSourceTab) EditorTab.Source else EditorTab.Options
            message = container.strings.t("layers.editor.errors.${issue.message}")
            return
        }
        saving = true
        val fields = draft.withGeneratedIds(id ?: "layer-${System.currentTimeMillis()}").layerFields()
        scope.launch {
            val ok = if (canvasId == null) container.layerEditsStore.save(fields, existing)
            else container.canvasesStore.saveStyleLayer(CanvasStyleLayer.make(id ?: newCanvasId("cl"), fields), canvasId) != BodySave.Failed
            saving = false
            if (!ok) {
                message = container.strings.t("layers.editor.saveFailed")
                return@launch
            }
            pristine = draft
            val name = draft.name.trim()
            val key = if (editing) "layers.editor.saved" else if (canvasId != null) "layers.editor.addedToCanvas" else "layers.editor.created"
            container.historyStore.show(container.strings.t(key, mapOf("name" to name)))
            navigator.back()
            if (startsAsImagery) navigator.navigate(Route.SatelliteImagery)
        }
    }

    val raise = LocalSheetRaise.current
    Column(Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) raise() }) {
        SheetHeader(t(if (editing) "layers.editor.editTitle" else if (draft.type == LAYER_TYPE_IMAGERY) "layers.editor.newImageryTitle" else "layers.editor.newTitle")) {
            val previewLabel = t(if (previewing) "layers.editor.previewOn" else "layers.editor.previewOff")
            IconButton(onClick = { previewing = !previewing }, modifier = Modifier.semantics { contentDescription = previewLabel }) {
                LucideIcon(if (previewing) "Eye" else "EyeOff", 20.dp, tint = if (previewing) LocalContentColor.current else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(onClick = ::save, enabled = !saving, contentPadding = ButtonDefaults.ContentPadding) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp) else Text(t("general.save"))
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val iconLabel = t("layers.meta.fields.icon")
            ItemIcon(draft.icon ?: "Layers", Modifier.clickable(role = Role.Button) { pickingIcon = true }.semantics { contentDescription = iconLabel },
                size = ItemIconSize.Md, variant = ItemIconVariant.Ghost)
            OutlinedTextField(draft.name, { draft = draft.copy(name = it) }, placeholder = { Text(t("layers.editor.namePlaceholder")) }, singleLine = true,
                modifier = Modifier.weight(1f).padding(start = 12.dp))
        }
        (previewError?.let { t("layers.editor.previewFailed", mapOf("error" to it)) } ?: message)?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 16.dp))
        }
        PrimaryTabRow(selectedTabIndex = tab.ordinal) {
            EditorTab.entries.forEach { entry ->
                Tab(selected = tab == entry, onClick = { tab = entry }, text = { Text(t("layers.editor.tabs.${entry.key}")) })
            }
        }
        Column(Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            when (tab) {
                EditorTab.Source -> LayerSourceForm(draft, { draft = it }, onImport = { importing = true })
                EditorTab.Style -> LayerStyleForm(draft) { draft = it }
                EditorTab.Options -> LayerOptionsForm(draft, canBeImagery = canvasId == null) { draft = it }
            }
        }
    }

    if (importing) StyleImportDialog(onDismiss = { importing = false }) { candidate ->
        importing = false
        val imported = candidateToDraft(candidate)
        draft = if (draft.name.isNotEmpty()) imported.copy(name = draft.name) else imported
        tab = EditorTab.Style
    }
    if (pickingIcon) ModalBottomSheet(onDismissRequest = { pickingIcon = false }) {
        IconPicker(IconChoice(draft.icon ?: "", "lucide", "cobalt"), { draft = draft.copy(icon = it.icon); pickingIcon = false }, lucideOnly = true)
    }
    if (confirmDiscard) AlertDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text(t("general.unsavedChanges.title")) },
        text = { Text(t("general.unsavedChanges.description")) },
        confirmButton = { TextButton(onClick = { confirmDiscard = false; pristine = draft; navigator.back() }) { Text(t("general.unsavedChanges.discard"), color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text(t("general.unsavedChanges.keepEditing")) } },
    )
}
