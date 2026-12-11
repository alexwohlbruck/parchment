package app.parchment.components.sheet

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Tells the sheet or panel holding a view its title, which TalkBack announces as the pane opens. */
val LocalPaneTitle = staticCompositionLocalOf<(String) -> Unit> { {} }

/**
 * A content view's title row, as Google Maps' sheets have it: the title, then [trailing] actions, then the sheet's back
 * and close when the view draws them ([SheetControls.inHeader]); otherwise it stays clear of the sheet's own buttons.
 */
@Composable
fun SheetHeader(title: String, modifier: Modifier = Modifier, trailing: (@Composable RowScope.() -> Unit)? = null) {
    val reportTitle = LocalPaneTitle.current
    SideEffect { reportTitle(title) }
    val inHeader = LocalSheetControls.current.inHeader
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = if (inHeader) 4.dp else SHEET_ACTIONS_INSET, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).semantics { heading() },
        )
        trailing?.invoke(this)
        if (inHeader) SheetHeaderControls()
    }
}
