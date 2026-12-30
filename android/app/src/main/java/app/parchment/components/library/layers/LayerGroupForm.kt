package app.parchment.components.library.layers

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.collections.FormRow
import app.parchment.components.library.collections.IconChoice
import app.parchment.components.library.collections.IconPicker
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.t
import app.parchment.lib.layers.LayerGroup
import app.parchment.stores.library.LayerGroupDraft
import kotlinx.coroutines.launch

/** `LayerGroupForm` as a full-screen dialog: name, a Lucide icon and Visible. [editing] null creates a group at the end. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LayerGroupForm(editing: LayerGroup?, onDismiss: () -> Unit) {
    val edits = LocalAppContainer.current.layerEditsStore
    val scope = rememberCoroutineScope()
    val name = rememberTextFieldState(editing?.name.orEmpty())
    var icon by remember { mutableStateOf(editing?.icon) }
    var visible by remember { mutableStateOf(editing?.showInLayerSelector ?: true) }
    var picking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    fun save() {
        saving = true
        val draft = LayerGroupDraft(name.text.toString().trim(), icon, visible)
        scope.launch {
            val saved = if (editing == null) edits.createGroup(draft) else edits.updateGroup(editing, draft)
            saving = false
            if (saved) onDismiss()
        }
    }

    Dialog(onDismissRequest = { if (picking) picking = false else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PageScaffold(
            topBar = {
                PageTopAppBar(
                    title = { Text(t(if (picking) "layers.groups.fields.icon" else if (editing == null) "layers.groups.create" else "layers.groups.edit")) },
                    navigationIcon = {
                        IconButton(onClick = { if (picking) picking = false else onDismiss() }) {
                            Icon(painterResource(if (picking) R.drawable.ic_arrow_back else R.drawable.ic_close), contentDescription = t(if (picking) "general.back" else "general.close"))
                        }
                    },
                    actions = {
                        if (!picking) TextButton(onClick = ::save, enabled = name.text.isNotBlank() && !saving) { Text(t("general.save")) }
                    },
                )
            },
        ) { padding ->
            if (picking) {
                IconPicker(IconChoice(icon ?: "", "lucide", "ink"), { icon = it.icon; picking = false }, Modifier.padding(padding), lucideOnly = true)
                return@PageScaffold
            }
            Column(
                Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                OutlinedTextField(
                    state = name,
                    label = { Text(t("layers.groups.fields.name")) },
                    placeholder = { Text(t("layers.groups.fields.namePlaceholder")) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth(),
                )
                FormRow(Modifier.clickable(role = Role.Button) { picking = true }) {
                    ItemIcon(icon ?: "Folder", size = ItemIconSize.Md, variant = ItemIconVariant.Ghost)
                    Column(Modifier.weight(1f)) {
                        Text(t("layers.groups.fields.icon"), style = MaterialTheme.typography.bodyLarge)
                        if (icon == null) Text(t("layers.groups.fields.iconPlaceholder"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
                }
                FormRow(Modifier.clickable(role = Role.Switch) { visible = !visible }) {
                    Text(t("layers.groups.fields.visible"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Switch(visible, { visible = it })
                }
            }
        }
    }
}
