package app.parchment.components.library.canvas

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.copyText
import app.parchment.components.ui.t
import app.parchment.types.SavedCanvas
import kotlinx.coroutines.launch

/** `CanvasPrivacySection`'s link: Create a share link, or the link with Copy and Revoke this link, which asks first. */
@Composable
internal fun CanvasLink(canvas: SavedCanvas, enabled: Boolean) {
    if (canvas.isPrivate) return
    val store = LocalAppContainer.current.canvasesStore
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val copied = t("canvases.share.copied")
    var confirmRevoke by remember { mutableStateOf(false) }
    val url = store.linkUrl(canvas)
    if (url == null) {
        FilledTonalButton(
            onClick = { scope.launch { store.createLink(canvas.id)?.let { copyText(context, it, copied) } } },
            enabled = enabled,
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(painterResource(R.drawable.ic_link), contentDescription = null, modifier = Modifier.size(18.dp))
            Text(t("canvases.share.create"), modifier = Modifier.padding(start = 8.dp))
        }
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerHighest, RoundedCornerShape(8.dp)).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SelectionContainer(Modifier.weight(1f)) {
                Text(url, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { copyText(context, url, copied) }, enabled = enabled) {
                Icon(painterResource(R.drawable.ic_content_copy), contentDescription = t("canvases.share.copy"), modifier = Modifier.size(20.dp))
            }
        }
        TextButton(onClick = { confirmRevoke = true }, enabled = enabled, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 8.dp)) {
            Text(t("canvases.share.revoke"), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (confirmRevoke) {
        ConfirmDialog(
            title = t("canvases.share.revokeConfirm.title"),
            text = t("canvases.share.revokeConfirm.description"),
            confirmLabel = t("canvases.share.revoke"),
            onConfirm = { scope.launch { store.revokeLink(canvas.id) } },
            onDismiss = { confirmRevoke = false },
            destructive = true,
        )
    }
}
