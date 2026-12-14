package app.parchment.components.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * A list row at the web's density (parity.md step 4): ListItem's slots and type roles, but 48 dp tall for one
 * line and only as tall as its text for two, where ListItem would make it 72 dp. A row with a [menu] opens it on a
 * long-press or a secondary click.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CompactListRow(
    headline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    supporting: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    startPadding: Dp = 16.dp,
    menu: RowMenuState? = null,
) {
    Row(
        modifier
            .fillMaxWidth()
            .then(if (menu != null) Modifier.rowMenuTrigger(menu) else Modifier)
            .then(
                when {
                    onClick != null && menu != null -> Modifier.combinedClickable(onLongClick = menu::show, onClick = onClick)
                    onClick != null -> Modifier.clickable(onClick = onClick)
                    else -> Modifier
                },
            )
            .heightIn(min = 48.dp)
            .padding(start = startPadding, end = if (trailing != null) 4.dp else 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        leading?.let { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) { Box(contentAlignment = Alignment.Center) { it() } } }
        Column(Modifier.weight(1f)) {
            CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyLarge, LocalContentColor provides MaterialTheme.colorScheme.onSurface) { headline() }
            supporting?.let {
                CompositionLocalProvider(LocalTextStyle provides MaterialTheme.typography.bodyMedium, LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) { it() }
            }
        }
        trailing?.let { CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurfaceVariant) { it() } }
    }
}
