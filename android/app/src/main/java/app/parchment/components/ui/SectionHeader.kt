package app.parchment.components.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R

/** A page-level section heading. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        modifier = modifier.semantics { heading() },
    )
}

/**
 * The web's small `SectionHeader`: a muted label over a block, with an optional [count] badge and, when
 * [onClick] opens a fuller view, a trailing chevron.
 */
@Composable
fun BlockHeader(title: String, modifier: Modifier = Modifier, count: String? = null, onClick: (() -> Unit)? = null) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.heightIn(min = 32.dp).clickable(role = Role.Button, onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() },
        )
        count?.let {
            Badge(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = color) { Text(it) }
        }
        if (onClick != null) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = color)
            }
        }
    }
}
