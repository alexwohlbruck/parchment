package app.parchment.components.friends

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.SettingsSectionTitle
import app.parchment.components.ui.copyText
import app.parchment.components.ui.t
import app.parchment.lib.identity.friendDisplayName
import app.parchment.stores.friends.PinStatus
import app.parchment.types.Friendship
import kotlinx.coroutines.launch

/** The friend page's Security panel: the safety number to compare, verification, and both keys to copy. */
@Composable
fun FriendSecurity(friend: Friendship, safetyNumber: String?) {
    val container = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val records by container.friendKeyPinsStore.records.collectAsStateWithLifecycle()
    val record = records[app.parchment.lib.identity.Handle.canonical(friend.friendHandle)]
    LaunchedEffect(friend) { container.friendKeyPinsStore.check(friend) }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(t("friends.detail.security"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 8.dp))
        if (record?.status != PinStatus.Mismatch && safetyNumber != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSection(
                    listOf(
                        SettingsRow(
                            headline = safetyNumber,
                            leading = { SettingsIcon(painterResource(if (record?.verified == true) R.drawable.ic_verified_user else R.drawable.ic_shield)) },
                            trailing = if (record?.verified == true) {
                                { Text(t("friends.detail.verified"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                            } else {
                                {
                                    FilledTonalButton(onClick = { scope.launch { container.friendKeyPinsStore.markVerified(friend) } }, enabled = record != null) {
                                        Text(t("friends.detail.markVerified"))
                                    }
                                }
                            },
                        ),
                    ),
                    title = t("friends.detail.safetyNumber"),
                    footer = t("friends.detail.safetyNumberDescription", mapOf("name" to friendDisplayName(friend))),
                )
            }
        }
        KeySection(t("friends.detail.encryptionKey"), friend.friendEncryptionKey)
        KeySection(t("friends.detail.signingKey"), friend.friendSigningKey)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun KeySection(title: String, key: String?) {
    val context = LocalContext.current
    Column {
        SettingsSectionTitle(title)
        Surface(shape = ListItemDefaults.segmentedShapes(0, 1).shape, color = ListItemDefaults.segmentedColors().containerColor) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SelectionContainer(Modifier.weight(1f)) {
                    Text(key ?: "—", style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
                }
                key?.let {
                    IconButton(onClick = { copyText(context, it, title) }) { Icon(painterResource(R.drawable.ic_content_copy), contentDescription = t("general.copy")) }
                }
            }
        }
    }
}
