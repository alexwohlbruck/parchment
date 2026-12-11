package app.parchment.components.auth

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.lib.i18n.t
import app.parchment.lib.time.mediumDate
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsSection
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.types.Passkey

/** A passkey's recovery slot, for the Recovery column (13). */
enum class PasskeyRecovery { On, Off, NeedsIdentity }

/** The user's passkeys, like the web's `PasskeyList`. [passkeys] is null until they load. */
@Composable
fun PasskeyList(
    passkeys: List<Passkey>?,
    onDelete: (Passkey) -> Unit,
    recovery: (Passkey) -> PasskeyRecovery = { PasskeyRecovery.NeedsIdentity },
    onTurnOnRecovery: (Passkey) -> Unit = {},
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val rows = when {
        passkeys == null -> listOf(SettingsRow(headline = "", loading = true))
        passkeys.isEmpty() -> listOf(
            SettingsRow(
                headline = stringResource(R.string.settings__auth__passkeys__empty),
                leading = { Icon(painterResource(R.drawable.ic_passkey), contentDescription = null, tint = muted, modifier = Modifier.size(20.dp)) },
            ),
        )
        else -> passkeys.map { passkey -> passkeyRow(passkey, muted, onDelete, recovery(passkey), onTurnOnRecovery) }
    }
    SettingsSection(rows)
}

@Composable
private fun passkeyRow(passkey: Passkey, muted: Color, onDelete: (Passkey) -> Unit, recovery: PasskeyRecovery, onTurnOn: (Passkey) -> Unit) =
    SettingsRow(
        headline = passkey.name,
        supporting = listOfNotNull(
            stringResource(if (passkey.backedUp) R.string.settings__auth__passkeys__columns__synced else R.string.settings__auth__passkeys__notSynced),
            mediumDate(passkey.createdAt)?.let { t(R.string.settings__auth__passkeys__added, mapOf("date" to it)) },
        ).joinToString(" · "),
        leading = { SettingsIcon(painterResource(R.drawable.ic_passkey)) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
            when (recovery) {
                PasskeyRecovery.On -> Text(stringResource(R.string.settings__auth__passkeys__recoveryOn), style = MaterialTheme.typography.labelMedium, color = muted)
                PasskeyRecovery.Off -> TextButton(onClick = { onTurnOn(passkey) }) {
                    Text(stringResource(R.string.settings__auth__passkeys__turnOn))
                }
                PasskeyRecovery.NeedsIdentity -> Text(stringResource(R.string.settings__auth__passkeys__setupIdentityFirst), style = MaterialTheme.typography.labelMedium, color = muted)
            }
            IconButton(onClick = { onDelete(passkey) }) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.settings__auth__passkeys__deleteAction),
                    tint = muted,
                )
            }
            }
        },
    )
