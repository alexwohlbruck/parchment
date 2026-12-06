package app.parchment.components.auth

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.lib.time.mediumDate
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsSection
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.types.Passkey

/** The user's passkeys, like the web's `PasskeyList`. [passkeys] is null until they load. */
@Composable
fun PasskeyList(passkeys: List<Passkey>?, onDelete: (Passkey) -> Unit) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val rows = when {
        passkeys == null -> listOf(SettingsRow(headline = "", loading = true))
        passkeys.isEmpty() -> listOf(
            SettingsRow(
                headline = stringResource(R.string.passkeys_empty),
                leading = { Icon(painterResource(R.drawable.ic_passkey), contentDescription = null, tint = muted, modifier = Modifier.size(20.dp)) },
            ),
        )
        else -> passkeys.map { passkey -> passkeyRow(passkey, muted, onDelete) }
    }
    SettingsSection(rows)
}

@Composable
private fun passkeyRow(passkey: Passkey, muted: Color, onDelete: (Passkey) -> Unit) =
    SettingsRow(
        headline = passkey.name,
        supporting = listOfNotNull(
            stringResource(if (passkey.backedUp) R.string.passkeys_synced else R.string.passkeys_not_synced),
            mediumDate(passkey.createdAt)?.let { stringResource(R.string.passkeys_added, it) },
        ).joinToString(" · "),
        leading = { SettingsIcon(painterResource(R.drawable.ic_passkey)) },
        trailing = {
            IconButton(onClick = { onDelete(passkey) }) {
                Icon(
                    painterResource(R.drawable.ic_delete),
                    contentDescription = stringResource(R.string.passkeys_delete_action),
                    tint = muted,
                )
            }
        },
    )
