package app.parchment.components.map.layers

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.i18n.t
import app.parchment.lib.layers.LayerAppearance
import app.parchment.lib.layers.PreviewPath

private const val PREVIEW_WIDTH = 100f
private const val PREVIEW_HEIGHT = 42f

/** One selectable preview tile per appearance, as a radio group, and the selected one's legend. */
@Composable
fun LayerAppearancePicker(
    appearances: List<LayerAppearance>,
    selected: String,
    paths: List<PreviewPath>,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (appearance in appearances) {
                val isSelected = appearance.id == selected
                OptionCard(
                    selected = isSelected,
                    modifier = Modifier
                        .weight(1f)
                        .clip(CardDefaults.outlinedShape)
                        .selectable(isSelected, role = Role.RadioButton) { if (!isSelected) onSelect(appearance.id) },
                ) {
                    AppearancePreview(appearance, paths)
                    Text(
                        t(appearance.name),
                        style = MaterialTheme.typography.labelMedium,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
                    )
                }
            }
        }
        appearances.find { it.id == selected }?.legend?.let { legend ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val style = MaterialTheme.typography.labelSmall
                val color = MaterialTheme.colorScheme.onSurfaceVariant
                Text(t(legend.from), style = style, color = color)
                Box(
                    Modifier
                        .weight(1f)
                        .height(6.dp)
                        .clip(CircleShape)
                        .background(Brush.horizontalGradient(legend.colors.map(::cssColor))),
                )
                Text(t(legend.to), style = style, color = color)
            }
        }
    }
}

/** The appearance's swatch strokes along the shared streets, stretched to the tile like the web's SVG. */
@Composable
private fun AppearancePreview(appearance: LayerAppearance, paths: List<PreviewPath>) {
    val parsed = remember(paths) { paths.map { PathParser().parsePathString(it.d).toPath() to it.width } }
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        if (parsed.isEmpty()) return@Canvas
        val scaleX = size.width / PREVIEW_WIDTH
        val scaleY = size.height / PREVIEW_HEIGHT
        val scale = (scaleX + scaleY) / 2
        appearance.swatch.forEachIndexed { index, swatch ->
            val (path, width) = parsed[index % parsed.size]
            val scaled = androidx.compose.ui.graphics.Path().apply {
                addPath(path)
                transform(Matrix().apply { scale(scaleX, scaleY) })
            }
            val dash = swatch.dash?.split(' ', ',')?.mapNotNull { it.toFloatOrNull()?.times(scale) }?.takeIf { it.size >= 2 }
            drawPath(
                scaled,
                color = cssColor(swatch.color),
                style = Stroke(
                    width = width * scale,
                    cap = StrokeCap.Round,
                    pathEffect = dash?.let { PathEffect.dashPathEffect(it.toFloatArray()) },
                ),
            )
        }
    }
}

private fun cssColor(value: String) = parseCssColor(value)?.let(::Color) ?: Color.Transparent
