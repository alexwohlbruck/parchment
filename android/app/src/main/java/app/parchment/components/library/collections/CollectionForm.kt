package app.parchment.components.library.collections

import app.parchment.components.ui.groupedContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.library.DataItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.services.library.CollectionDraft
import app.parchment.stores.identity.IdentityStatus
import app.parchment.types.Collection
import app.parchment.types.CollectionScheme
import app.parchment.types.CollectionRole
import app.parchment.components.library.privacy.PrivacyConfirm
import app.parchment.components.library.privacy.PrivacySection
import app.parchment.components.library.privacy.PrivacySubject
import kotlinx.coroutines.launch

/**
 * `collection-dialog.ts` and `CollectionForm`, as a full-screen dialog: name, icon, description and, when
 * creating, the privacy tiles. [editing] null creates; [onSaved] gets the new or changed collection.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CollectionForm(
    editing: Collection?,
    onDismiss: () -> Unit,
    onView: (String) -> Unit = {},
    onSaved: (Collection) -> Unit = {},
    initialScheme: String = CollectionScheme.SERVER_KEY,
) {
    val container = LocalAppContainer.current
    val identity by container.identityStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val name = rememberTextFieldState(editing?.name.orEmpty())
    val description = rememberTextFieldState(editing?.description.orEmpty())
    var icon by remember { mutableStateOf(IconChoice(editing?.icon ?: "Bookmark", editing?.iconPack ?: "lucide", editing?.iconColor ?: "cobalt")) }
    var scheme by remember { mutableStateOf(editing?.scheme ?: initialScheme) }
    var picking by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var switchTo by remember { mutableStateOf<String?>(null) }
    val canSave = name.text.isNotBlank() && !saving

    fun save() {
        saving = true
        val draft = CollectionDraft(name.text.toString().trim(), description.text.toString().trim(), icon.icon, icon.iconPack, icon.color, scheme)
        scope.launch {
            val saved = if (editing == null) container.collectionsStore.create(draft, onView) else container.collectionsStore.update(editing.id, draft)
            saving = false
            if (saved != null) {
                onSaved(saved)
                onDismiss()
            }
        }
    }

    Dialog(onDismissRequest = { if (picking) picking = false else onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PageScaffold(
            topBar = {
                PageTopAppBar(
                    title = { Text(t(if (picking) "general.icon" else if (editing == null) "library.dialog.createCollection.title" else "library.dialog.editCollection.title")) },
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
                return@PageScaffold
            }
            Column(
                Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text(t("library.dialog.createCollection.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(
                    state = name,
                    label = { Text(t("general.name")) },
                    placeholder = { Text(t("library.form.placeholders.collectionName")) },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth(),
                )
                FormRow(Modifier.clickable(role = Role.Button) { picking = true }) {
                    DataItemIcon(icon.icon, icon.iconPack, icon.color, size = ItemIconSize.Md)
                    Text(t("general.icon"), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null)
                }
                OutlinedTextField(
                    state = description,
                    label = { Text(t("general.description")) },
                    placeholder = { Text(t("library.form.placeholders.collectionDescription")) },
                    lineLimits = TextFieldLineLimits.MultiLine(minHeightInLines = 3, maxHeightInLines = 6),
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
                    PrivacySection(
                        scheme = editing.scheme,
                        hasIdentity = identity.status == IdentityStatus.Ready,
                        onSwitch = { switchTo = it },
                        readonly = editing.role != null && editing.role != CollectionRole.OWNER,
                        enabled = !saving,
                    )
                }
                androidx.compose.foundation.layout.Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (editing != null) switchTo?.let { target ->
        PrivacyConfirm(PrivacySubject.Collection, target, onDismiss = { switchTo = null }, onConfirm = {
            saving = true
            scope.launch {
                container.historyStore.show(container.strings.t("library.privacy.switching"))
                val switched = container.sharingStore.switchPrivacy(editing, target)
                saving = false
                if (switched == null) return@launch container.historyStore.error(container.strings.t("library.privacy.switchFailed"))
                container.historyStore.show(container.strings.t("library.privacy.switched"))
                onDismiss()
            }
        })
    }
}

@Composable
internal fun FormRow(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

/** One of `PrivacyPicker`'s two tiles; Private waits for the identity. */
@Composable
internal fun PrivacyTile(value: String, icon: String, selected: String, enabled: Boolean, modifier: Modifier, onSelect: (String) -> Unit) {
    val isSelected = value == selected
    Card(
        onClick = { onSelect(value) },
        enabled = enabled,
        border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.alpha(if (enabled) 1f else 0.5f).semantics { this.selected = isSelected },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LucideIcon(icon, 20.dp, tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
            Text(t("library.privacy.schemes.$value.title"), style = MaterialTheme.typography.titleSmall)
            Text(
                t(if (enabled) "library.privacy.schemes.$value.description" else "library.privacy.needsIdentity"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
