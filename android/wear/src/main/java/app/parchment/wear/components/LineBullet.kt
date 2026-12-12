package app.parchment.wear.components

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import app.parchment.lib.transit.bulletHex
import app.parchment.lib.transit.bulletTextColor
import app.parchment.lib.transit.isCompactBullet
import app.parchment.lib.transit.LabelNudge
import app.parchment.services.transit.labelNudge
import kotlin.math.roundToInt

/** Exception E2: a transit line's bullet in its own colours, which are data; sized to the label text style. */
@Composable
fun LineBullet(name: String, colour: String?, textColour: String?, modifier: Modifier = Modifier, description: String = name) {
    val fill = Color("#${bulletHex(colour)}".toColorInt())
    val ink = Color(bulletTextColor(colour, textColour).toColorInt())
    val compact = isCompactBullet(name)
    val style = MaterialTheme.typography.labelMedium
    val nudge = rememberLabelNudge(name, style)
    val side = maxOf(MIN_SIDE, with(LocalDensity.current) { (style.fontSize * SIDE_PER_TEXT).toDp() })
    Box(
        modifier
            .clearAndSetSemantics { contentDescription = description }
            .defaultMinSize(minWidth = side, minHeight = side)
            .background(fill, if (compact) CircleShape else RoundedCornerShape(6.dp))
            .padding(horizontal = if (compact) 0.dp else 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(name, Modifier.inkCentred(nudge), color = ink, style = style, maxLines = 1)
    }
}

/** The bullet's height follows its label at any font scale: 22 dp at the default size. */
private val MIN_SIDE = 22.dp
private const val SIDE_PER_TEXT = 1.7f

@Composable
private fun rememberLabelNudge(label: String, style: TextStyle): LabelNudge {
    val resolver = LocalFontFamilyResolver.current
    val px = with(LocalDensity.current) { style.fontSize.toPx() }
    return remember(label, style, resolver, px) {
        val face = resolver.resolve(style.fontFamily ?: FontFamily.Default, style.fontWeight ?: FontWeight.Normal).value as? Typeface
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px }.labelNudge(label)
    }
}

/** Places the text so its ink, not its line box, sits at the centre of the bullet. */
private fun Modifier.inkCentred(nudge: LabelNudge) = layout { measurable, constraints ->
    val text = measurable.measure(constraints)
    val baseline = text[FirstBaseline]
    layout(text.width, text.height) {
        val dy = if (baseline == AlignmentLine.Unspecified) 0f else text.height / 2f + nudge.baseline - baseline
        text.place(nudge.dx.roundToInt(), dy.roundToInt())
    }
}
