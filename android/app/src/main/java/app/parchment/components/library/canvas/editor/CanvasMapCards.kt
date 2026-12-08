package app.parchment.components.library.canvas.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.map.MapCanvasState
import app.parchment.components.place.card.cssColor
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.t
import app.parchment.lib.canvas.InspectedFeature
import app.parchment.lib.canvas.InspectedValue
import app.parchment.lib.canvas.datastyle.DataLegend
import app.parchment.types.Coordinates
import kotlin.math.roundToInt

/** A tapped feature's properties, in a card pinned above the point and following the camera. */
@Composable
fun FeatureCallout(map: MapCanvasState, at: Coordinates, feature: InspectedFeature, title: String, onClose: () -> Unit) {
    val uri = LocalUriHandler.current
    ElevatedCard(
        colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier
            .widthIn(max = 280.dp)
            .layout { measurable, constraints ->
                val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(0, 0) {
                    map.cameraMoves
                    val (x, y) = map.screenLocation(at) ?: return@layout
                    val margin = 8.dp.roundToPx()
                    val left = (x - placeable.width / 2).roundToInt().coerceIn(margin, (constraints.maxWidth - placeable.width - margin).coerceAtLeast(margin))
                    placeable.place(IntOffset(left, (y - placeable.height - 12.dp.roundToPx()).roundToInt()))
                }
            },
    ) {
        Column(Modifier.padding(start = 12.dp, top = 4.dp, bottom = 12.dp).heightIn(max = 240.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(feature.title ?: title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                IconButton(onClick = onClose) { Icon(painterResource(R.drawable.ic_close), contentDescription = t("canvases.inspect.close")) }
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (feature.rows.isEmpty()) Text(t("canvases.inspect.noDetails"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                for (row in feature.rows) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(row.label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(96.dp))
                    val value = row.value
                    Text(
                        value.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (value is InspectedValue.Link) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (value is InspectedValue.Link) IconButton(onClick = { uri.openUri(value.href) }, modifier = Modifier.size(20.dp)) {
                        LucideIcon("ExternalLink", 14.dp, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
}

/** The legend: a small card at the top leading corner, folding to a chip. */
@Composable
fun CanvasLegendCard(legends: List<Pair<String, DataLegend>>, folded: Boolean, onFold: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.statusBarsPadding().padding(start = 12.dp, top = 8.dp)) {
        if (folded) {
            AssistChip(onClick = { onFold(false) }, label = { Text(t("canvases.legend.title")) }, leadingIcon = { LucideIcon("List", 16.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant) })
            return@Box
        }
        ElevatedCard(Modifier.widthIn(max = 220.dp)) {
            Column(Modifier.padding(start = 12.dp, bottom = 12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(t("canvases.legend.title"), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onFold(true) }, modifier = Modifier.size(36.dp)) { Icon(painterResource(R.drawable.ic_expand_more), contentDescription = t("canvases.legend.title")) }
                }
                Column(Modifier.padding(end = 12.dp).heightIn(max = 220.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((name, legend) in legends) LegendBlock(name, legend)
                }
            }
        }
    }
}

@Composable
private fun LegendBlock(name: String, legend: DataLegend) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(name, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        when (legend) {
            is DataLegend.Heatmap -> {
                Box(Modifier.fillMaxWidth().size(height = 8.dp, width = 160.dp).background(Brush.horizontalGradient(legend.stops.map(::cssColor)), RoundedCornerShape(4.dp)))
                Row(Modifier.fillMaxWidth()) {
                    Text(t("canvases.legend.fewer"), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    Text(t("canvases.legend.more"), style = MaterialTheme.typography.labelSmall)
                }
            }
            is DataLegend.Category -> {
                legend.items.forEach { Swatch(it.color, it.label) }
                legend.other?.let { Swatch(it, t("canvases.legend.other")) }
            }
            is DataLegend.Value -> legend.items.forEach { Swatch(it.color, it.label) }
            is DataLegend.Simple -> Unit
        }
    }
}

@Composable
private fun Swatch(color: String, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        Box(Modifier.size(10.dp).offset(y = 0.dp).background(cssColor(color), RoundedCornerShape(2.dp)))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}
