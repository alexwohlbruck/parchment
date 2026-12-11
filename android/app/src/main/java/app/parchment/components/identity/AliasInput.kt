package app.parchment.components.identity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.lib.api.ApiException
import app.parchment.lib.identity.Handle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class Availability { Checking, Available, Taken }

/** The web's `AliasInput` with `useAliasAvailability`: checked 400 ms after typing stops. */
@Composable
fun AliasInput(initial: String, onDone: () -> Unit) {
    val store = LocalAppContainer.current.identityStore
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    var alias by remember { mutableStateOf(initial) }
    var availability by remember { mutableStateOf<Availability?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val valid = Handle.isValidAlias(alias)

    LaunchedEffect(alias) {
        availability = null
        if (!valid || alias == initial) return@LaunchedEffect
        availability = Availability.Checking
        delay(AVAILABILITY_DELAY_MS)
        availability = try {
            if (store.isAliasAvailable(alias)) Availability.Available else Availability.Taken
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = alias,
            onValueChange = { alias = it.trim(); error = null },
            placeholder = { Text(stringResource(R.string.onboarding__alias__placeholder)) },
            singleLine = true,
            isError = (alias.isNotEmpty() && !valid) || availability == Availability.Taken,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None),
            trailingIcon = {
                when (availability) {
                    Availability.Checking -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Availability.Available -> Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    else -> {}
                }
            },
            supportingText = {
                val message = when {
                    error != null -> error
                    availability == Availability.Taken -> stringResource(R.string.onboarding__alias__aliasTaken)
                    alias.isNotEmpty() && !valid -> stringResource(R.string.onboarding__alias__hint)
                    else -> null
                }
                message?.let { Text(it) }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
            TextButton(onClick = onDone) { Text(stringResource(R.string.general__cancel)) }
            Button(
                enabled = valid && alias != initial && availability != Availability.Taken && !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        try {
                            store.updateAlias(alias)
                            onDone()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = (e as? ApiException)?.serverMessage ?: resources.getString(R.string.friends__identity__updateFailed)
                        }
                        saving = false
                    }
                },
            ) { Text(stringResource(R.string.general__save)) }
        }
    }
}

private const val AVAILABILITY_DELAY_MS = 400L
