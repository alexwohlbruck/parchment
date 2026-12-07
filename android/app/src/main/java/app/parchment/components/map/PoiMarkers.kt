package app.parchment.components.map

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.IconResources
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.mapstyle.PoiBadgeColors
import app.parchment.lib.mapstyle.PoiBadgeMetrics
import app.parchment.lib.mapstyle.PoiBadgePalette
import app.parchment.lib.mapstyle.PoiLook
import kotlin.math.ceil
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.LayoutPropertyValue
import org.maplibre.android.style.layers.PaintPropertyValue
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.PropertyValue
import org.maplibre.android.style.layers.SymbolLayer

// The pieces map markers share with the basemap's own POIs: its badge colours and metrics, its lettering, and the badge drawing.

/** The basemap's POI badge colours and metrics, once loaded. */
@Composable
internal fun rememberPoiBadges(): Pair<PoiBadgePalette, PoiBadgeMetrics>? {
    val container = LocalAppContainer.current
    val badges by produceState<Pair<PoiBadgePalette, PoiBadgeMetrics>?>(null) {
        val service = container.basemapStyleService
        val colors = service.dataFile("poi-badge-colors.json")?.let(PoiBadgePalette::parse) ?: return@produceState
        value = colors to (service.dataFile("poi-badge-metrics.json")?.let(PoiBadgePalette::parseMetrics) ?: PoiBadgeMetrics())
    }
    return badges
}

/** The lettering a label takes when the style has no labelled POI layer to borrow from (`POI_LABEL_LAYOUT`). */
private val FALLBACK_LAYOUT: Array<PropertyValue<*>> = arrayOf(
    PropertyFactory.textSize(13f),
    PropertyFactory.textFont(arrayOf("DIN Pro Medium", "Arial Unicode MS Regular")),
    PropertyFactory.textMaxWidth(7f),
    PropertyFactory.textLineHeight(1.05f),
    PropertyFactory.textOffset(arrayOf(0f, 1f)),
    PropertyFactory.textAnchor("top"),
)

/** The basemap's POI lettering on [this], or [FALLBACK_LAYOUT] when the style has no labelled POI layer. */
internal fun SymbolLayer.applyPoiLook(look: PoiLook?) {
    if (look == null) setProperties(*FALLBACK_LAYOUT) else applyProperties(look.layout, paint = false)
}

/** Sets style-JSON properties on the layer; one the engine refuses is skipped. */
internal fun SymbolLayer.applyProperties(properties: Map<String, JsonElement>, paint: Boolean) {
    for ((name, json) in properties) {
        val value = styleValue(name, json) ?: continue
        runCatching { setProperties(if (paint) PaintPropertyValue(name, value) else LayoutPropertyValue(name, value)) }
    }
}

/** A style-JSON value as the engine takes it: an expression, a number, a string, a boolean or an array of them. */
private fun styleValue(name: String, json: JsonElement): Any? = when (json) {
    is JsonPrimitive -> when {
        json.isString -> json.content
        json.booleanOrNull != null -> json.booleanOrNull
        else -> json.floatOrNull
    }
    is JsonArray -> {
        val items = json.filterIsInstance<JsonPrimitive>()
        when {
            items.size != json.size -> runCatching { Expression.Converter.convert(json.toString()) }.getOrNull()
            items.all { !it.isString } -> items.mapNotNull { it.floatOrNull }.toTypedArray()
            // A font stack is a list of names, not an expression.
            name == "text-font" && items.all { it.isString } && items.first().content !in setOf("literal", "step", "match", "case", "coalesce") ->
                items.map { it.content }.toTypedArray()
            name.endsWith("-anchor") && name.startsWith("text-variable") -> items.map { it.content }.toTypedArray()
            else -> runCatching { Expression.Converter.convert(json.toString()) }.getOrNull()
        }
    }
    else -> null
}

/**
 * Draws a badge as `composeBadge` does: a soft lift under it, a ring outside the plate, the plate, and the glyph in the ink,
 * at the device's density so the engine draws it at [PoiBadgeMetrics.plateSize] points.
 */
internal class BadgeRenderer(private val context: Context, private val metrics: PoiBadgeMetrics) {
    private val displayMetrics = context.resources.displayMetrics
    private val density = displayMetrics.density

    fun render(pack: String, icon: String, colors: PoiBadgeColors): Bitmap {
        val plate = (metrics.plateSize / 2 * density).toFloat()
        val ring = (metrics.ringWidth * density).toFloat()
        val blur = (metrics.liftBlur * density).toFloat()
        val drop = (metrics.liftDrop * density).toFloat()
        val outer = plate + ring
        val size = ceil(2 * (outer + 2 * blur + drop)).toInt()
        val bitmap = Bitmap.createBitmap(displayMetrics, size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val c = size / 2f
        fun paint(css: String) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = parseCssColor(css) ?: 0 }

        canvas.drawCircle(c, c + drop, outer, paint(colors.lift).apply { if (blur > 0) maskFilter = BlurMaskFilter(2 * blur, BlurMaskFilter.Blur.NORMAL) })
        canvas.drawCircle(c, c, outer, paint(colors.ring))
        canvas.drawCircle(c, c, plate, paint(colors.plate))
        val glyph = (metrics.plateSize * metrics.glyphRatio * density).toFloat()
        val ink = parseCssColor(colors.ink) ?: 0
        if (pack == "maki") drawMaki(canvas, icon, c, glyph, ink) else drawLucide(canvas, icon, c, glyph, ink)
        return bitmap
    }

    private fun drawLucide(canvas: Canvas, icon: String, c: Float, glyph: Float, ink: Int) {
        val text = IconResources.lucide(context).glyph(icon, fallback = "MapPin")
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ink
            typeface = lucideTypeface(context)
            textSize = glyph
            textAlign = Paint.Align.CENTER
        }
        val bounds = android.graphics.Rect().also { paint.getTextBounds(text, 0, text.length, it) }
        canvas.drawText(text, c, c - bounds.exactCenterY(), paint)
    }

    private fun drawMaki(canvas: Canvas, icon: String, c: Float, glyph: Float, ink: Int) {
        val drawable = ContextCompat.getDrawable(context, IconResources.maki(context, icon))?.mutate() ?: return
        drawable.setTint(ink)
        val half = glyph / 2
        drawable.setBounds((c - half).toInt(), (c - half).toInt(), (c + half).toInt(), (c + half).toInt())
        drawable.draw(canvas)
    }

    companion object {
        @Volatile private var lucide: Typeface? = null

        fun lucideTypeface(context: Context): Typeface =
            lucide ?: (ResourcesCompat.getFont(context, R.font.lucide) ?: Typeface.DEFAULT).also { lucide = it }
    }
}
