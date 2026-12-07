package app.parchment.components.auth

import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.api.ServerUrl
import app.parchment.lib.api.ServerUrlCheck
import app.parchment.lib.i18n.t
import kotlinx.coroutines.launch

/** The status green the place view uses for open. */
private val CONNECTED = Color(PaletteHue.Forest.shade(500))

/** The sign-in screen's server field: the saved servers, whether each answers, and a way to add one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerSelect(
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
) {
    val store = LocalAppContainer.current.serverStore
    val selected by store.selected.collectAsStateWithLifecycle()
    val saved by store.saved.collectAsStateWithLifecycle()
    val servers = remember(saved, selected) { (saved + selected).distinct() }
    val reachable = remember { mutableStateMapOf<String, Boolean>() }
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    var adding by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(expanded, servers) {
        val toCheck = if (expanded) servers else listOf(selected)
        toCheck.forEach { url -> launch { reachable[url] = store.isReachable(url) } }
    }

    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = ServerUrl.display(selected),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(stringResource(R.string.auth__signIn__server)) },
            leadingIcon = { ReachabilityDot(reachable[selected]) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            servers.forEach { url ->
                DropdownMenuItem(
                    text = { Text(ServerUrl.display(url), maxLines = 1) },
                    onClick = {
                        store.select(url)
                        expanded = false
                    },
                    leadingIcon = { ReachabilityDot(reachable[url]) },
                    trailingIcon = {
                        ServerTrailing(
                            selected = url == selected,
                            removable = store.isRemovable(url),
                            label = ServerUrl.display(url),
                            onRemove = { store.remove(url) },
                        )
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(stringResource(R.string.auth__server__addCustom)) },
                onClick = {
                    expanded = false
                    adding = true
                },
                leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
            )
        }
    }

    if (adding) {
        AddServerDialog(
            onAdd = {
                store.select(it)
                adding = false
            },
            onDismiss = { adding = false },
        )
    }
}

@Composable
private fun ServerTrailing(selected: Boolean, removable: Boolean, label: String, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null)
        if (removable) {
            IconButton(onClick = onRemove) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = t(R.string.auth__server__remove, mapOf("name" to label)))
            }
        }
    }
}

/** Green when the server answers `GET /`, red when it doesn't, neutral while checking. */
@Composable
private fun ReachabilityDot(reachable: Boolean?) {
    val (color, label) = when (reachable) {
        null -> MaterialTheme.colorScheme.outlineVariant to stringResource(R.string.auth__server__status__checking)
        true -> CONNECTED to stringResource(R.string.auth__server__status__connected)
        false -> MaterialTheme.colorScheme.error to stringResource(R.string.auth__server__status__unreachable)
    }
    Box(Modifier.size(24.dp).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
    }
}

@Composable
private fun AddServerDialog(onAdd: (String) -> Unit, onDismiss: () -> Unit) {
    var address by rememberSaveable { mutableStateOf("") }
    var check by remember { mutableStateOf<ServerUrlCheck?>(null) }
    val focus = remember { FocusRequester() }

    fun submit() {
        val result = ServerUrl.validate(address)
        check = result
        if (result is ServerUrlCheck.Valid) onAdd(result.url)
    }

    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.auth__server__addTitle)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.auth__server__addDescription))
                val error = when (check) {
                    ServerUrlCheck.InvalidUrl -> stringResource(R.string.auth__server__invalidUrl)
                    ServerUrlCheck.InvalidProtocol -> stringResource(R.string.auth__server__invalidProtocol)
                    else -> null
                }
                OutlinedTextField(
                    value = address,
                    onValueChange = {
                        address = it
                        check = null
                    },
                    placeholder = { Text(stringResource(R.string.server_add_placeholder)) },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Uri,
                        imeAction = ImeAction.Done,
                        autoCorrectEnabled = false,
                    ),
                    keyboardActions = KeyboardActions(onDone = { submit() }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = ::submit, enabled = address.isNotBlank()) {
                Text(stringResource(R.string.general__continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.general__cancel)) }
        },
    )
}
