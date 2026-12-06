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
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.types.Passkey
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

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
                headline = stringResource(R.string.passkeys_empty),
                leading = { Icon(painterResource(R.drawable.ic_passkey), contentDescription = null, tint = muted) },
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
            stringResource(if (passkey.backedUp) R.string.passkeys_synced else R.string.passkeys_not_synced),
            addedDate(passkey.createdAt)?.let { stringResource(R.string.passkeys_added, it) },
        ).joinToString(" · "),
        leading = { Icon(painterResource(R.drawable.ic_passkey), contentDescription = null) },
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
            when (recovery) {
                PasskeyRecovery.On -> Text(stringResource(R.string.settings_auth_passkeys_recoveryOn), style = MaterialTheme.typography.labelMedium, color = muted)
                PasskeyRecovery.Off -> TextButton(onClick = { onTurnOn(passkey) }) {
                    Text(stringResource(R.string.settings_auth_passkeys_turnOn))
                }
                PasskeyRecovery.NeedsIdentity -> Text(stringResource(R.string.settings_auth_passkeys_setupIdentityFirst), style = MaterialTheme.typography.labelMedium, color = muted)
            }
            IconButton(onClick = { onDelete(passkey) }) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.passkeys_delete_action),
                    tint = muted,
                )
            }
            }
        },
    )

private fun addedDate(createdAt: String): String? = runCatching {
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.parse(createdAt).atZone(ZoneId.systemDefault()))
}.getOrNull()
