package app.parchment.components.library.canvas

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.library.collections.FormRow
import app.parchment.components.library.collections.IconChoice
import app.parchment.components.library.collections.IconPicker
import app.parchment.components.library.collections.PrivacyTile
import app.parchment.components.library.privacy.PrivacyConfirm
import app.parchment.components.library.privacy.PrivacySection
import app.parchment.components.library.privacy.PrivacySubject
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.services.library.CanvasDraft
import app.parchment.stores.identity.IdentityStatus
import app.parchment.types.CollectionScheme
import app.parchment.types.SavedCanvas
import kotlinx.coroutines.launch

/**
 * `CanvasDialog` as a full-screen dialog: the icon beside the name, the description, and privacy, chosen when
 * creating and switched after, with a shareable canvas's link. [editing] null creates; [onCreated] opens the new canvas.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CanvasDialog(editing: SavedCanvas?, onDismiss: () -> Unit, onCreated: (SavedCanvas) -> Unit = {}, initialScheme: String = CollectionScheme.SERVER_KEY) {
    val container = LocalAppContainer.current
    val store = container.canvasesStore
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val name = rememberTextFieldState(editing?.name.orEmpty())
    val description = rememberTextFieldState(editing?.description.orEmpty())
    var icon by remember { mutableStateOf(IconChoice(editing?.icon ?: "Map", "lucide", editing?.iconColor ?: "iris")) }
    var scheme by remember { mutableStateOf(editing?.scheme ?: initialScheme) }
    var picking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var switchTo by remember { mutableStateOf<String?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val canvases by store.canvases.collectAsStateWithLifecycle()
    val canSave = name.text.isNotBlank() && !saving

    fun save() {
        if (!canSave) return
        saving = true
        val draft = CanvasDraft(name.text.toString().trim(), description.text.toString().trim(), icon.icon, icon.color, scheme)
        scope.launch {
            val saved = if (editing == null) store.create(draft) else store.rename(editing.id, draft)
            saving = false
            if (saved != null) {
                onDismiss()
                if (editing == null) onCreated(saved)
            }
        }
    }

    Dialog(onDismissRequest = { if (picking) picking = false else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            topBar = {
                TopAppBar(
                    title = { Text(t(if (picking) "general.icon" else if (editing == null) "canvases.dialog.newTitle" else "canvases.dialog.editTitle")) },
                    navigationIcon = {
                        IconButton(onClick = { if (picking) picking = false else onDismiss() }) {
                            Icon(painterResource(if (picking) R.drawable.ic_arrow_back else R.drawable.ic_close), contentDescription = t(if (picking) "general.back" else "general.close"))
                        }
                    },
                    actions = {
                        if (!picking) TextButton(onClick = ::save, enabled = canSave) { Text(t(if (editing == null) "general.create" else "general.save")) }
                    },
                )
            },
        ) { padding ->
            if (picking) {
                IconPicker(icon, { icon = it }, Modifier.padding(padding))
                return@Scaffold
            }
            Column(
                Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(t("canvases.dialog.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    FilledTonalIconButton(onClick = { picking = true }) { DataItemIcon(icon.icon, icon.iconPack, icon.color, size = ItemIconSize.Sm) }
                    OutlinedTextField(
                        state = name,
                        placeholder = { Text(t("canvases.dialog.namePlaceholder")) },
                        lineLimits = TextFieldLineLimits.SingleLine,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        onKeyboardAction = { save() },
                        modifier = Modifier.weight(1f),
                    )
                }
                OutlinedTextField(
                    state = description,
                    placeholder = { Text(t("canvases.dialog.descriptionPlaceholder")) },
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 2, maxHeightInLines = 2),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (editing == null) {
                    Text(t("library.privacy.label"), style = MaterialTheme.typography.titleSmall)
                    val ready = identity.status == IdentityStatus.Ready
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        PrivacyTile(CollectionScheme.SERVER_KEY, "Globe", scheme, enabled = true, Modifier.weight(1f)) { scheme = it }
                        PrivacyTile(CollectionScheme.USER_E2EE, "Lock", scheme, enabled = ready, Modifier.weight(1f)) { scheme = it }
                    }
                } else {
                    val current = canvases.firstOrNull { it.id == editing.id } ?: editing
                    PrivacySection(
                        scheme = current.scheme,
                        hasIdentity = identity.status == IdentityStatus.Ready,
                        onSwitch = { switchTo = it },
                        enabled = !saving,
                    ) { CanvasLink(current, enabled = !saving) }
                }
            }
        }
    }
    if (editing != null) switchTo?.let { target ->
        PrivacyConfirm(PrivacySubject.Canvas, target, onDismiss = { switchTo = null }, onConfirm = {
            saving = true
            val strings = container.strings
            scope.launch {
                val progress = launch { snackbar.showSnackbar(strings.t("library.privacy.switching")) }
                val switched = store.changeScheme(editing.id, target)
                saving = false
                progress.cancel()
                snackbar.showSnackbar(strings.t(if (switched != null) "library.privacy.switched" else "library.privacy.switchFailed"))
            }
        })
    }
}

