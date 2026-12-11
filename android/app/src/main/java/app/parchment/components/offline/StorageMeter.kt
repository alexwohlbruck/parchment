package app.parchment.components.offline

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.offline.formatBytes
import androidx.compose.ui.graphics.Color
import app.parchment.lib.color.PaletteHue
import app.parchment.lib.color.shade

/** One slice of the meter: an included option or Use offline row and what it takes. */
data class StoragePart(val id: String, val label: String, val bytes: Double, val color: ThemeColor)

/** `StorageMeter.vue`: a 6 dp bar split by what each part of an area takes, with a wrapping legend. */
@Composable
fun StorageMeter(parts: List<StoragePart>, modifier: Modifier = Modifier) {
    val shown = parts.filter { it.bytes > 0 }
    val total = shown.sumOf { it.bytes }.coerceAtLeast(1.0)
    val description = shown.joinToString { "${it.label} ${formatBytes(it.bytes)}" }
    Column(modifier.clearAndSetSemantics { contentDescription = description }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            horizontalArrangement = Arrangement.spacedBy(1.dp),
        ) {
            shown.forEach { part ->
                val weight by animateFloatAsState((part.bytes / total).toFloat().coerceAtLeast(0.001f), label = "meter-${part.id}")
                Box(Modifier.weight(weight).fillMaxHeight().background(paletteColor(part.color)))
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            shown.forEach { part ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(paletteColor(part.color)))
                    Text(part.label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(formatBytes(part.bytes), style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

private fun paletteColor(color: ThemeColor) = color.hue?.let { Color(it.shade(500)) } ?: NEUTRAL
private val NEUTRAL = Color(PaletteHue.Ink.shade(400))
