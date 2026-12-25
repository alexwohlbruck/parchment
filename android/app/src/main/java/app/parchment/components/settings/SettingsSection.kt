package app.parchment.components.settings

import app.parchment.components.ui.groupedContainer
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.TextPlaceholder

/** How tall a row stands and how its text is set. */
enum class SettingsRowStyle(val minHeight: Dp) {
    /** A setting or a link on a page: the minimum touch target, growing to fit a description. */
    Page(48.dp),

    /** A search result: title over subtitle. */
    Result(56.dp),

    /** A page on the Settings root: its name over what it holds. */
    Root(56.dp),
}

class SettingsRow(
    val headline: String,
    val supporting: String? = null,
    val leading: (@Composable () -> Unit)? = null,
    val trailing: (@Composable () -> Unit)? = null,
    val onClick: (() -> Unit)? = null,
    /** Draws the text as placeholders, for a row whose data hasn't loaded. */
    val loading: Boolean = false,
    /** An action that can't be undone in place, such as signing out. */
    val destructive: Boolean = false,
    val style: SettingsRowStyle = SettingsRowStyle.Page,
    /** Drawn right after the headline, such as the sync scope control. */
    val headlineAccessory: (@Composable () -> Unit)? = null,
    /** Drawn under the row from the text's start, such as a slider. */
    val below: (@Composable () -> Unit)? = null,
    /** Drawn under the supporting text in the text column, such as a status line. */
    val caption: (@Composable () -> Unit)? = null,
)

/**
 * A group of compact rows drawn as one segmented block, with an optional title and footer like the
 * web's `SettingsSection`. [flash] rings the block briefly, for a section a search result landed on.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsSection(
    rows: List<SettingsRow>,
    modifier: Modifier = Modifier,
    title: String? = null,
    titleAccessory: (@Composable () -> Unit)? = null,
    footer: String? = null,
    flash: Boolean = false,
) {
    Column(modifier) {
        if (title != null) SettingsSectionTitle(title, titleAccessory)
        Column(
            Modifier.flashRing(flash, ListItemDefaults.segmentedShapes(0, 1).shape),
            verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        ) {
            rows.forEachIndexed { index, row ->
                SettingsRowItem(row, ListItemDefaults.segmentedShapes(index, rows.size).shape)
            }
        }
        if (footer != null) {
            Text(
                footer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp),
            )
        }
    }
}

@Composable
fun SettingsSectionTitle(title: String, accessory: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.padding(start = 16.dp, bottom = if (accessory == null) 8.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.semantics { heading() },
        )
        accessory?.invoke()
    }
}

/** A page row's leading glyph: plain, 20 dp, in the row's text colour. */
@Composable
fun SettingsIcon(painter: Painter) {
    Icon(painter, contentDescription = null, modifier = Modifier.size(ROW_ICON))
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun SettingsRowItem(row: SettingsRow, shape: Shape, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val container = colors.groupedContainer
    val content = @Composable {
        val described = row.loading || row.supporting != null
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (row.below != null) SLIDER_HEADER else row.style.minHeight)
                    .padding(horizontal = 16.dp, vertical = if (described && row.style == SettingsRowStyle.Page) 8.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                row.leading?.let { leading ->
                    Box(Modifier.padding(end = 12.dp), contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { leading() }
                    }
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(if (row.style == SettingsRowStyle.Page) 0.dp else 2.dp)) {
                    Headline(row)
                    when {
                        row.loading -> TextPlaceholder(SUPPORTING_PLACEHOLDER)
                        row.supporting != null -> Text(
                            row.supporting,
                            style = if (row.style == SettingsRowStyle.Page) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = if (row.style == SettingsRowStyle.Page) Int.MAX_VALUE else 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    row.caption?.invoke()
                }
                row.trailing?.let { trailing ->
                    Box(Modifier.padding(start = 12.dp), contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides colors.onSurfaceVariant) { trailing() }
                    }
                }
            }
            row.below?.let { below ->
                Box(Modifier.fillMaxWidth().padding(start = if (row.leading != null) LEADING_TEXT_START else 16.dp, end = 16.dp, bottom = 8.dp)) { below() }
            }
        }
    }
    if (row.onClick != null) {
        Surface(onClick = row.onClick, modifier = modifier, shape = shape, color = container, content = content)
    } else {
        Surface(modifier = modifier, shape = shape, color = container, content = content)
    }
}

@Composable
private fun Headline(row: SettingsRow) {
    if (row.loading) return TextPlaceholder(HEADLINE_PLACEHOLDER)
    val style = when (row.style) {
        SettingsRowStyle.Root -> MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
        else -> MaterialTheme.typography.bodyLarge
    }
    val color = if (row.destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    if (row.headlineAccessory == null) {
        return Text(row.headline, style = style, color = color, maxLines = HEADLINE_LINES, overflow = TextOverflow.Ellipsis)
    }
    // Inline, so the accessory follows the last word when the title wraps.
    val accessory = row.headlineAccessory
    Text(
        buildAnnotatedString {
            append(row.headline)
            appendInlineContent(ACCESSORY_ID)
        },
        style = style,
        color = color,
        inlineContent = mapOf(
            ACCESSORY_ID to InlineTextContent(Placeholder(ACCESSORY_WIDTH, ACCESSORY_HEIGHT, PlaceholderVerticalAlign.TextCenter)) { accessory() },
        ),
    )
}

private const val ACCESSORY_ID = "accessory"
private val ACCESSORY_WIDTH = 28.sp
private val ACCESSORY_HEIGHT = 24.sp

/** The web's `.is-flashing`: a 4 dp primary ring at 18 % that fades out over half a second. */
@Composable
private fun Modifier.flashRing(flash: Boolean, shape: Shape): Modifier {
    if (!flash) return this
    val alpha = remember { Animatable(FLASH_ALPHA) }
    LaunchedEffect(Unit) { alpha.animateTo(0f, tween(FLASH_MS, delayMillis = FLASH_DELAY_MS)) }
    val primary = MaterialTheme.colorScheme.primary
    return drawBehind {
        val ring = FLASH_RING.toPx()
        val outline = shape.createOutline(Size(size.width + ring, size.height + ring), layoutDirection, this)
        drawContext.transform.translate(-ring / 2, -ring / 2)
        drawOutline(outline, primary.copy(alpha = alpha.value), style = Stroke(ring))
        drawContext.transform.translate(ring / 2, ring / 2)
    }
}

private val ROW_ICON = 20.dp

/** Where a page row's text starts beside its 20 dp icon. */
private val LEADING_TEXT_START = 48.dp

/** A row with content under it is already taller than the touch target. */
private val SLIDER_HEADER = 40.dp
private const val HEADLINE_LINES = 2
private val FLASH_RING = 4.dp
private const val FLASH_ALPHA = 0.18f
private const val FLASH_MS = 500

/** Lets the scroll to the section land before the ring fades. */
private const val FLASH_DELAY_MS = 400
private val HEADLINE_PLACEHOLDER = 120.dp
private val SUPPORTING_PLACEHOLDER = 180.dp
