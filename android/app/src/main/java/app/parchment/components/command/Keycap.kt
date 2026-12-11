package app.parchment.components.command

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.parchment.lib.shortcuts.KeyChord
import app.parchment.lib.shortcuts.keycaps

/** One key as the palette hints it: `labelMedium` in an `outline` keycap, as 24f specifies. */
@Composable
fun Keycap(label: String, modifier: Modifier = Modifier) {
    Text(
        label,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = modifier
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.extraSmall)
            .defaultMinSize(minWidth = 22.dp)
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** A shortcut's keycaps, right-aligned on a palette row; hidden from screen readers, which hear the row's name. */
@Composable
fun ChordHint(chord: KeyChord, modifier: Modifier = Modifier) {
    Row(modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        keycaps(chord).forEach { Keycap(it) }
    }
}
