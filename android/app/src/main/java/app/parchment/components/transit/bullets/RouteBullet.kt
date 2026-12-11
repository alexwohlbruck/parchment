package app.parchment.components.transit.bullets

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import app.parchment.components.ui.CappedFontScale
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.transit.BulletGeometry
import app.parchment.lib.transit.BulletShape
import app.parchment.lib.transit.bulletGeometry
import app.parchment.lib.transit.bulletTextColor
import app.parchment.lib.transit.isCompactBullet
import app.parchment.lib.transit.LabelNudge
import app.parchment.services.transit.labelNudge
import kotlin.math.roundToInt

/** The web's bullet sizes: box height, horizontal padding and glyph size. */
enum class BulletSize(val height: Dp, val padding: Dp, val glyph: TextUnit) {
    Sm(22.dp, 6.dp, 12.sp),
    Md(26.dp, 8.dp, 14.sp),
    Lg(34.dp, 10.dp, 18.sp),
}

/**
 * The web's `RouteBullet`: a line's coloured badge in Portolan's curated [shape], a 1:1 box for one or two glyphs and
 * a pill for a word. [color] and [textColor] are GTFS hex, with or without `#`; with no colour it takes the primary
 * with its own glyph colour. [height] overrides the size's box for a bullet set into a fixed rail.
 */
@Composable
fun RouteBullet(
    label: String,
    color: String?,
    textColor: String?,
    modifier: Modifier = Modifier,
    size: BulletSize = BulletSize.Sm,
    shape: String? = null,
    height: Dp = size.height,
    title: String? = null,
) = CappedFontScale {
    val compact = isCompactBullet(label)
    // The box grows with the glyph, so a scaled label never clips.
    val grow = with(LocalDensity.current) { size.glyph.toDp().value / size.glyph.value }.coerceAtLeast(1f)
    val boxHeight = height * grow
    val geometry = remember(shape, compact, boxHeight) { bulletGeometry(BulletShape.of(shape), compact, boxHeight.value.toDouble()) }
    val outline = remember(geometry) { geometry.toShape() }
    val background = color?.let { parseCssColor("#" + it.removePrefix("#"))?.let(::Color) } ?: MaterialTheme.colorScheme.primary
    val ink = color?.let { parseCssColor(bulletTextColor(it, textColor))?.let(::Color) } ?: MaterialTheme.colorScheme.onPrimary
    val nudge = rememberLabelNudge(label, size.glyph)
    val finish = if (geometry.clipped) Modifier else Modifier.shadow(1.dp, outline).border(0.5.dp, Color.White.copy(alpha = 0.15f), outline)
    Box(
        modifier
            .then(title?.let { Modifier.semantics { contentDescription = it } } ?: Modifier)
            .then(finish)
            .height(geometry.height.dp)
            .defaultMinSize(minWidth = geometry.minWidth.dp)
            .background(background, outline)
            .padding(horizontal = size.padding),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = ink,
            style = TextStyle(fontSize = size.glyph, fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.inkCentred(nudge).offset(y = geometry.textShift.dp),
        )
    }
}

/** [label]'s nudge in the bullet's own face and size, measured the way the text will draw. */
@Composable
private fun rememberLabelNudge(label: String, glyph: TextUnit): LabelNudge {
    val resolver = LocalFontFamilyResolver.current
    val px = with(LocalDensity.current) { glyph.toPx() }
    return remember(label, resolver, px) {
        val face = resolver.resolve(FontFamily.Default, FontWeight.SemiBold).value as? Typeface
        Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = px }.labelNudge(label)
    }
}

/** Places the text so its ink, not its line box, sits at the centre of the space it's given. */
private fun Modifier.inkCentred(nudge: LabelNudge) = layout { measurable, constraints ->
    val text = measurable.measure(constraints)
    val baseline = text[FirstBaseline]
    layout(text.width, text.height) {
        val dy = if (baseline == AlignmentLine.Unspecified) 0f else text.height / 2f + nudge.baseline - baseline
        text.place(nudge.dx.roundToInt(), dy.roundToInt())
    }
}

private fun BulletGeometry.toShape(): Shape {
    polygon?.let { points ->
        return GenericShape { size, _ ->
            points.forEachIndexed { i, (x, y) ->
                if (i == 0) moveTo(x.toFloat() * size.width, y.toFloat() * size.height) else lineTo(x.toFloat() * size.width, y.toFloat() * size.height)
            }
            close()
        }
    }
    if (corners.all { it.isInfinite() }) return CircleShape
    val (topStart, topEnd, bottomEnd, bottomStart) = corners.map { it.dp }
    return RoundedCornerShape(topStart, topEnd, bottomEnd, bottomStart)
}
