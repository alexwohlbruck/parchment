package app.parchment.components.sharing

import app.parchment.components.ui.groupedContainer
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Card
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.copyText
import app.parchment.components.ui.rememberStrings
import app.parchment.components.ui.t
import app.parchment.stores.library.ShareProblemException
import app.parchment.types.Collection
import kotlinx.coroutines.launch

/** `GeneralAccessSection`: Restricted with Create link, or Anyone with the link with the link itself, Copy and Revoke. */
@Composable
internal fun GeneralAccessSection(collection: Collection, busy: Boolean, snackbar: SnackbarHostState, setBusy: (Boolean) -> Unit) {
    val sharing = LocalAppContainer.current.sharingStore
    val context = LocalContext.current
    val strings = rememberStrings()
    val scope = rememberCoroutineScope()

    fun run(block: suspend () -> Unit) {
        setBusy(true)
        scope.launch {
            try {
                block()
            } catch (e: ShareProblemException) {
                snackbar.showSnackbar(strings.t(e.problem.key))
            }
            setBusy(false)
        }
    }

    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("sharing.generalAccess.title"), style = MaterialTheme.typography.titleSmall)
        if (collection.isPrivate) {
            Text(t("sharing.generalAccess.privateHint"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            return@Column
        }
        val url = sharing.linkUrl(collection)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(
                        painterResource(if (url == null) R.drawable.ic_lock else R.drawable.ic_public),
                        contentDescription = null,
                        tint = if (url == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    val state = if (url == null) "restricted" else "anyoneWithLink"
                    Column(Modifier.weight(1f)) {
                        Text(t("sharing.generalAccess.$state.title"), style = MaterialTheme.typography.bodyLarge)
                        Text(t("sharing.generalAccess.$state.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (url == null) {
                    FilledTonalButton(onClick = { run { sharing.createLink(collection) } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                        Text(t("sharing.generalAccess.restricted.enableAction"))
                    }
                } else {
                    SelectionContainer {
                        Text(url, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(
                            onClick = {
                                try {
                                    copyText(context, url, strings.t("sharing.publicLink.copied"))
                                } catch (_: Exception) {
                                    scope.launch { snackbar.showSnackbar(strings.t("sharing.errors.copyFailed")) }
                                }
                            },
                            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
                        ) {
                            Icon(painterResource(R.drawable.ic_content_copy), contentDescription = null, modifier = Modifier.size(18.dp))
                            Text(t("sharing.generalAccess.anyoneWithLink.copyAction"), modifier = Modifier.padding(start = 8.dp))
                        }
                        TextButton(onClick = { run { sharing.revokeLink(collection) } }, enabled = !busy) {
                            Text(t("sharing.generalAccess.anyoneWithLink.revokeAction"))
                        }
                    }
                }
            }
        }
    }
}
