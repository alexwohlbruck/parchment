package app.parchment.components.car

import android.content.Context
import androidx.car.app.model.CarIcon
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.IconCompat
import app.parchment.components.map.MarkerRenderer
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.customTileColors
import app.parchment.lib.car.CarPlaceIcon
import app.parchment.stores.place.CategoryPaletteStore
import app.parchment.stores.place.colorFor
import java.util.concurrent.ConcurrentHashMap

/**
 * A place's POI icon as the phone's place card draws it: the glyph on a solid circle in its category colour, baked once
 * per glyph and colour, untinted so the host keeps the colour.
 */
class CarPlaceIcons(context: Context, private val palette: CategoryPaletteStore) {
    private val renderer = MarkerRenderer(context)
    private val size = (ICON_DP * context.resources.displayMetrics.density).toInt()
    private val baked = ConcurrentHashMap<String, CarIcon>()

    fun icon(place: CarPlaceIcon?, dark: Boolean): CarIcon {
        val glyph = place ?: DEFAULT
        val css = glyph.color ?: palette.palette.value.colorFor(glyph.category, dark)
        val colors = customTileColors(css, ItemIconVariant.Solid, dark)
        val plate = colors.background.toArgb()
        val ink = colors.foreground.toArgb()
        return baked.getOrPut("${glyph.pack}/${glyph.icon}/$plate/$ink") {
            CarIcon.Builder(IconCompat.createWithBitmap(renderer.disc(glyph.pack, glyph.icon, plate, ink, size))).build()
        }
    }

    private companion object {
        /** Android Auto's list row image is 44 dp; drawn at twice that so it stays sharp when the host scales it. */
        const val ICON_DP = 88f
        val DEFAULT = CarPlaceIcon("MapPin", "lucide")
    }
}
