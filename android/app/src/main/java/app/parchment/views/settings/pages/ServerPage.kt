package app.parchment.views.settings.pages

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.Refresh
import app.parchment.components.settings.ServerStatusLabel
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.SettingsValue
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.api.ServerUrl
import app.parchment.stores.ServerStatus

@Composable
fun ServerPage(onBack: () -> Unit) {
    val server = LocalAppContainer.current.serverStore
    val selected by server.selected.collectAsStateWithLifecycle()
    val status by server.status.collectAsStateWithLifecycle()

    // Null while Custom is chosen.
    var preset by rememberSaveable { mutableStateOf(server.preset) }
    var customAddress by rememberSaveable { mutableStateOf(server.custom.value.orEmpty()) }
    var customInvalid by remember { mutableStateOf(false) }
    var customChosen by rememberSaveable { mutableStateOf(server.preset == null) }
    val addressFocus = remember { FocusRequester() }
    var focusAddress by remember { mutableStateOf(false) }

    fun applyCustom() {
        val url = ServerUrl.parse(customAddress)
        customInvalid = url == null
        if (url != null) {
            customAddress = url
            server.select(url)
        }
    }

    LaunchedEffect(Unit) { if (server.status.value == null) server.checkStatus() }
    LaunchedEffect(focusAddress) { if (focusAddress) addressFocus.requestFocus() }

    SettingsPage(
        title = stringResource(R.string.server_title),
        onBack = onBack,
        refresh = Refresh(status == ServerStatus.Checking, server::checkStatus),
    ) {
        item {
            SettingsSection(
                ServerPreset.entries.map { option ->
                    SettingsRow(
                        headline = option.label(),
                        supporting = ServerUrl.display(option.url),
                        leading = { RadioButton(selected = !customChosen && preset == option, onClick = null) },
                        onClick = {
                            preset = option
                            customChosen = false
                            customInvalid = false
                            server.select(option.url)
                        },
                    )
                } + SettingsRow(
                    headline = stringResource(R.string.server_custom),
                    leading = { RadioButton(selected = customChosen, onClick = null) },
                    onClick = {
                        customChosen = true
                        preset = null
                        if (customAddress.isEmpty()) focusAddress = true else applyCustom()
                    },
                ),
            )
        }
        if (customChosen) {
            item { CustomAddress(customAddress, customInvalid, addressFocus, { customAddress = it }, ::applyCustom) }
        }
        item {
            SettingsSection(
                rows = listOfNotNull(
                    SettingsRow(
                        headline = stringResource(R.string.server_status),
                        trailing = { ServerStatusLabel(status) },
                    ),
                    (status as? ServerStatus.Reachable)?.let {
                        SettingsRow(
                            headline = stringResource(R.string.server_version),
                            trailing = { SettingsValue(it.version) },
                        )
                    },
                ),
                footer = ServerUrl.display(selected),
            )
        }
    }
}

@Composable
private fun CustomAddress(
    value: String,
    invalid: Boolean,
    focusRequester: FocusRequester,
    onValueChange: (String) -> Unit,
    onSubmit: () -> Unit,
) {
    OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(stringResource(R.string.server_address)) },
            placeholder = { Text(stringResource(R.string.server_address_placeholder)) },
            singleLine = true,
            isError = invalid,
            supportingText = if (invalid) {
                { Text(stringResource(R.string.server_address_invalid)) }
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                autoCorrectEnabled = false,
            ),
            keyboardActions = KeyboardActions(onDone = { onSubmit() }),
            modifier = Modifier.fillMaxWidth().focusRequester(focusRequester),
        )
}


@Composable
private fun ServerPreset.label() = stringResource(
    when (this) {
        ServerPreset.Production -> R.string.server_production
        ServerPreset.Development -> R.string.server_development
    },
)
