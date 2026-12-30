package app.parchment.components.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.i18n.t
import app.parchment.types.OsmNoteComment
import java.net.URLEncoder
import java.text.DateFormat
import java.util.Date

/**
 * `NoteComment.vue`: a comment with its author and time, or a wordless resolve or reactivate as a caption between
 * hairlines.
 */
@Composable
fun NoteCommentRow(comment: OsmNoteComment, ownName: String?, ownAvatar: String?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val name = comment.user?.takeIf { it.isNotEmpty() } ?: t("notes.anonymous")
    val profile = comment.user?.let { "https://www.openstreetmap.org/user/${URLEncoder.encode(it, Charsets.UTF_8.name()).replace("+", "%20")}" }
    val colors = MaterialTheme.colorScheme
    if (comment.isBareAction) {
        Row(modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HorizontalDivider(Modifier.weight(1f))
            val action = t(if (comment.action == "closed") "notes.actionClosed" else "notes.actionReopened")
            Text(
                "$name $action",
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            HorizontalDivider(Modifier.weight(1f))
        }
        return
    }
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(colors.surfaceContainerHighest), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase(), style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
            if (ownAvatar != null && comment.user != null && comment.user == ownName) {
                AsyncImage(ownAvatar, contentDescription = null, modifier = Modifier.size(28.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    modifier = if (profile != null) Modifier.clickable { openInAppBrowser(context, profile) } else Modifier,
                )
                comment.epochMillis?.let {
                    Text(
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(it)),
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
            comment.text?.takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        }
    }
}
