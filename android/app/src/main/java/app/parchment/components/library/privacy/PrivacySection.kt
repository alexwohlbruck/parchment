package app.parchment.components.library.privacy

import app.parchment.components.ui.groupedContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.t
import app.parchment.types.CollectionScheme

/** What a privacy switch moves: a collection or a canvas, each with its own confirmation copy. */
enum class PrivacySubject(val key: String) { Collection("collection"), Canvas("canvas") }

/**
 * `PrivacySection`: the current scheme and the way to change it, as a tonal card. Going private waits for the identity;
 * non-owners only read. [content] sits under the note, for the canvas's link.
 */
@Composable
fun PrivacySection(
    scheme: String,
    hasIdentity: Boolean,
    onSwitch: (target: String) -> Unit,
    modifier: Modifier = Modifier,
    readonly: Boolean = false,
    enabled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    val private = scheme == CollectionScheme.USER_E2EE
    val target = if (private) CollectionScheme.SERVER_KEY else CollectionScheme.USER_E2EE
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(t("library.privacy.label"), style = MaterialTheme.typography.titleSmall)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
            Row(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = if (readonly) 12.dp else 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Icon(
                    painterResource(if (private) R.drawable.ic_lock else R.drawable.ic_public),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp).size(20.dp),
                )
                Column(Modifier.weight(1f)) {
                    Text(t("library.privacy.schemes.$scheme.title"), style = MaterialTheme.typography.bodyLarge)
                    Text(t("library.privacy.schemes.$scheme.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    when {
                        readonly -> {}
                        target == CollectionScheme.USER_E2EE && !hasIdentity -> Text(
                            t("library.privacy.needsIdentity"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 12.dp),
                        )
                        else -> TextButton(
                            onClick = { onSwitch(target) },
                            enabled = enabled,
                            contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp),
                            modifier = Modifier.align(Alignment.Start),
                        ) { Text(t("library.privacy.switchTo.$target")) }
                    }
                }
            }
        }
        content()
    }
}

/** The confirmation before re-packaging a record; both directions use the normal button style, since neither destroys anything. */
@Composable
fun PrivacyConfirm(subject: PrivacySubject, target: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = t("library.privacy.confirm.${subject.key}.$target.title"),
        text = t("library.privacy.confirm.${subject.key}.$target.description"),
        confirmLabel = t("library.privacy.switchTo.$target"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}
