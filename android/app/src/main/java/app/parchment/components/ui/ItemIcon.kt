package app.parchment.components.ui

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.color.TintVariant
import app.parchment.lib.color.getCustomColorTint
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.color.shade
import app.parchment.lib.icons.LucideNames
import app.parchment.lib.icons.makiDrawableName
import app.parchment.styles.LocalDarkTheme
import coil3.compose.AsyncImage
import java.util.concurrent.ConcurrentHashMap

enum class IconPack { Lucide, Maki }

enum class ItemIconSize(val tile: Dp, val glyph: Dp) {
    Xxs(16.dp, 10.dp),
    Xs(20.dp, 12.dp),
    Sm(32.dp, 16.dp),
    Md(40.dp, 20.dp),
    Lg(48.dp, 24.dp),
}

enum class ItemIconVariant { Solid, Ghost }

enum class ItemIconShape { Square, Circle }

/** The web's `ItemIcon`: a Lucide or Maki glyph, named by data, on a tile tinted from a theme or custom colour. */
@Composable
fun ItemIcon(
    icon: String,
    modifier: Modifier = Modifier,
    iconPack: IconPack = IconPack.Lucide,
    color: ThemeColor = ThemeColor.Cobalt,
    size: ItemIconSize = ItemIconSize.Md,
    variant: ItemIconVariant = ItemIconVariant.Solid,
    plain: Boolean = false,
    customColor: String? = null,
    shape: ItemIconShape = ItemIconShape.Square,
    imageUrl: String? = null,
) {
    ItemIconTile(modifier, color, size, variant, plain, customColor, shape, imageUrl) { tint ->
        val context = LocalContext.current
        when (iconPack) {
            IconPack.Maki -> Icon(
                painterResource(IconResources.maki(context, icon)),
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(size.glyph),
            )
            IconPack.Lucide -> LucideGlyph(IconResources.lucide(context).glyph(icon), size.glyph, tint)
        }
    }
}

/** The same tile around an app-chrome icon, for icons that don't come from data. */
@Composable
fun ItemIcon(
    icon: Painter,
    modifier: Modifier = Modifier,
    color: ThemeColor = ThemeColor.Cobalt,
    size: ItemIconSize = ItemIconSize.Md,
    variant: ItemIconVariant = ItemIconVariant.Solid,
    shape: ItemIconShape = ItemIconShape.Square,
) {
    ItemIconTile(modifier, color, size, variant, plain = false, customColor = null, shape, imageUrl = null) { tint ->
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size.glyph))
    }
}

private val lucideFont = FontFamily(Font(R.font.lucide))

/** A Lucide glyph by its stored name, outside any tile, for icons whose name comes from data. */
@Composable
fun LucideIcon(
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    fallback: String = "Folder",
) {
    val context = LocalContext.current
    Box(modifier) { LucideGlyph(IconResources.lucide(context).glyph(name, fallback), size, tint) }
}

@Composable
private fun LucideGlyph(glyph: String, size: Dp, tint: Color) {
    val fontSize = with(LocalDensity.current) { size.toSp() }
    Text(
        glyph,
        color = tint,
        style = TextStyle(
            fontFamily = lucideFont,
            fontSize = fontSize,
            lineHeight = fontSize,
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        ),
        modifier = Modifier.size(size),
    )
}

internal data class TileColors(val background: Color, val foreground: Color)

@Composable
private fun ItemIconTile(
    modifier: Modifier,
    color: ThemeColor,
    size: ItemIconSize,
    variant: ItemIconVariant,
    plain: Boolean,
    customColor: String?,
    shape: ItemIconShape,
    imageUrl: String?,
    glyph: @Composable (tint: Color) -> Unit,
) {
    val tileShape = if (shape == ItemIconShape.Circle) CircleShape else RoundedCornerShape(6.dp)
    val tile = modifier.size(size.tile).clip(tileShape)
    if (imageUrl != null) {
        AsyncImage(
            model = imageUrl,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = tile
                .background(MaterialTheme.colorScheme.background)
                .border(Dp.Hairline, MaterialTheme.colorScheme.outlineVariant, tileShape)
                .padding(2.dp),
        )
        return
    }
    val colors = when {
        plain -> TileColors(Color.Transparent, LocalContentColor.current)
        customColor != null -> customTileColors(customColor, variant, LocalDarkTheme.current)
        else -> themeTileColors(color, variant, LocalDarkTheme.current)
    }
    Box(tile.background(colors.background), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides colors.foreground) {
            glyph(colors.foreground)
        }
    }
}

@Composable
private fun themeTileColors(color: ThemeColor, variant: ItemIconVariant, dark: Boolean): TileColors {
    val washAlpha = if (dark) 0.2f else 0.1f
    val hue = color.hue ?: MaterialTheme.colorScheme.primary.let { return TileColors(it.copy(alpha = washAlpha), it) }
    fun shade(value: Int) = Color(hue.shade(value))
    return when (variant) {
        ItemIconVariant.Solid -> if (dark) TileColors(shade(800), shade(200)) else TileColors(shade(200), shade(800))
        ItemIconVariant.Ghost -> TileColors(shade(500).copy(alpha = washAlpha), shade(if (dark) 300 else 700))
    }
}

internal fun customTileColors(customColor: String, variant: ItemIconVariant, dark: Boolean): TileColors {
    val raw = parseCssColor(customColor)?.let(::Color) ?: Color.Transparent
    val tintVariant = if (variant == ItemIconVariant.Ghost) TintVariant.Ghost else TintVariant.Solid
    val tint = getCustomColorTint(customColor, tintVariant, dark) ?: return TileColors(raw, Color.White)
    val foreground = Color(parseCssColor(tint.foreground)!!)
    return when (variant) {
        ItemIconVariant.Solid -> TileColors(Color(parseCssColor(tint.background!!)!!), foreground)
        ItemIconVariant.Ghost -> TileColors(raw.copy(alpha = if (dark) 0.2f else 0.1f), foreground)
    }
}

/** The icon fonts and drawables an [ItemIcon] draws from, shared with the map's badges. */
internal object IconResources {
    @Volatile private var lucideNames: LucideNames? = null
    private val makiIds = ConcurrentHashMap<String, Int>()

    fun lucide(context: Context): LucideNames = lucideNames ?: synchronized(this) {
        lucideNames ?: context.assets.open("lucide-names.json").bufferedReader().use { LucideNames.parse(it.readText()) }
            .also { lucideNames = it }
    }

    @SuppressLint("DiscouragedApi")
    fun maki(context: Context, name: String): Int = makiIds.getOrPut(name) {
        val resources = context.resources
        fun id(drawable: String) = resources.getIdentifier(drawable, "drawable", context.packageName)
        id(makiDrawableName(name) { id(it) != 0 })
    }
}
