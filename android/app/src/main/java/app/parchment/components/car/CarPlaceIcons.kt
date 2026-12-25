package app.parchment.components.car

import android.content.Context
import androidx.car.app.model.CarIcon
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.IconCompat
import app.parchment.components.map.MarkerRenderer
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.customTileColors
import app.parchment.lib.car.CarPlaceIcon
import app.parchment.lib.color.parseCssColor
import app.parchment.lib.mapstyle.PoiBadgeMetrics
import app.parchment.lib.mapstyle.PoiBadgePalette
import app.parchment.services.map.BasemapStyleService
import app.parchment.stores.place.CategoryPaletteStore
import app.parchment.stores.place.colorFor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/**
 * A place's POI icon in its badge's colours on the phone's map, light or dark with the car; a saved place keeps its own
 * colour. Baked once per glyph and colour, untinted so the host keeps the colour.
 */
class CarPlaceIcons(context: Context, scope: CoroutineScope, styles: BasemapStyleService, private val palette: CategoryPaletteStore) {
    private val renderer = MarkerRenderer(context)
    private val size = (ICON_DP * context.resources.displayMetrics.density).toInt()
    private val baked = ConcurrentHashMap<String, CarIcon>()
    @Volatile private var badges: Pair<PoiBadgePalette, PoiBadgeMetrics>? = null

    init {
        scope.launch {
            val colors = styles.dataFile("poi-badge-colors.json")?.let(PoiBadgePalette::parse) ?: return@launch
            badges = colors to (styles.dataFile("poi-badge-metrics.json")?.let(PoiBadgePalette::parseMetrics) ?: PoiBadgeMetrics())
        }
    }

    fun icon(place: CarPlaceIcon?, dark: Boolean): CarIcon {
        val glyph = place ?: DEFAULT
        val disc = badgeDisc(glyph, dark) ?: tileDisc(glyph, dark)
        return baked.getOrPut("${glyph.pack}/${glyph.icon}/$disc") {
            val bitmap = renderer.disc(glyph.pack, glyph.icon, disc.plate, disc.ink, size, disc.ring, disc.ringShare)
            CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build()
        }
    }

    private data class Disc(val plate: Int, val ink: Int, val ring: Int = plate, val ringShare: Float = 0f)

    private fun badgeDisc(glyph: CarPlaceIcon, dark: Boolean): Disc? {
        if (glyph.color != null) return null
        val (colors, metrics) = badges ?: return null
        val badge = colors.colors(glyph.category ?: "default", if (dark) "dark" else "light") ?: return null
        val plate = parseCssColor(badge.plate) ?: return null
        val share = metrics.ringWidth / (metrics.plateSize / 2 + metrics.ringWidth)
        return Disc(plate, parseCssColor(badge.ink) ?: return null, parseCssColor(badge.ring) ?: plate, share.toFloat())
    }

    private fun tileDisc(glyph: CarPlaceIcon, dark: Boolean): Disc {
        val tile = customTileColors(glyph.color ?: palette.palette.value.colorFor(glyph.category, dark), ItemIconVariant.Solid, dark)
        return Disc(tile.background.toArgb(), tile.foreground.toArgb())
    }

    private companion object {
        /** Android Auto's list row image is 44 dp; drawn at twice that so it stays sharp when the host scales it. */
        const val ICON_DP = 88f
        val DEFAULT = CarPlaceIcon("MapPin", "lucide")
    }
}
