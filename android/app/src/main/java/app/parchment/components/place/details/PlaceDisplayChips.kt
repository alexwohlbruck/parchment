package app.parchment.components.place.details

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.icons.kebabToPascal
import app.parchment.types.DisplayChip

private val CHIP_HEIGHT = 28.dp

/** The server's display chips in a wrapping row; a chip with a [DisplayChip.searchId] browses places like it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlaceDisplayChips(chips: List<DisplayChip>, onSearch: (DisplayChip) -> Unit, modifier: Modifier = Modifier) {
    if (chips.isEmpty()) return
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        chips.forEach { chip -> PlaceChip(chip, onClick = chip.searchId?.let { { onSearch(chip) } }) }
    }
}

/** One chip: a 12-point Lucide glyph and label in a capsule; `negative` chips have no fill. */
@Composable
fun PlaceChip(chip: DisplayChip, onClick: (() -> Unit)?) {
    val negative = chip.sentiment == "negative"
    val container = if (negative) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant
    val content = if (negative) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
    val border = BorderStroke(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant)
    val icon = @Composable { LucideIcon(kebabToPascal(chip.icon), 12.dp, tint = content, fallback = "Info") }
    val label = @Composable { Text(chip.label, fontSize = 12.sp, color = content, maxLines = 1) }
    val chipContent = @Composable {
        Row(
            Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            icon()
            label()
        }
    }
    val chipModifier = Modifier.height(CHIP_HEIGHT)
    if (onClick != null) {
        Surface(onClick = onClick, shape = CircleShape, color = container, border = border, modifier = chipModifier) { chipContent() }
    } else {
        Surface(shape = CircleShape, color = container, border = border, modifier = chipModifier) { chipContent() }
    }
}
