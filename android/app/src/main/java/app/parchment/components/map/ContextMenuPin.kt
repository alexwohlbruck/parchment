package app.parchment.components.map

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.types.Coordinates
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Point

/** The pin a long press drops at [point]; [drop] animates it in, as a touch does but a secondary click doesn't. */
data class ContextPin(val id: Long, val point: Coordinates, val drop: Boolean)

private const val PIN_SOURCE = "context-menu-pin"
private const val PIN_LAYER = "context-menu-pin"
private const val DROP_FROM = -24f
private const val FADE_MS = 100

/** Draws [MapCanvasState.contextPin] above every layer, dropping it in once per pin; a style reload puts it back in place. */
@Composable
internal fun ContextMenuPinEffect(state: MapCanvasState) {
    val pin = state.contextPin
    val reduceMotion = rememberReduceMotion()
    val dropped = remember { object { var id: Long? = null } }
    LaunchedEffect(state.loadedStyle, pin) {
        val style = state.loadedStyle?.style ?: return@LaunchedEffect
        if (pin == null) {
            style.removeLayer(PIN_LAYER)
            style.removeSource(PIN_SOURCE)
            return@LaunchedEffect
        }
        val layer = style.showContextPin(pin.point)
        if (!pin.drop || reduceMotion || dropped.id == pin.id) return@LaunchedEffect
        dropped.id = pin.id
        val offset = Animatable(DROP_FROM)
        val opacity = Animatable(0f)
        layer.setProperties(PropertyFactory.iconTranslate(arrayOf(0f, DROP_FROM)), PropertyFactory.iconOpacity(0f))
        try {
            coroutineScope {
                launch {
                    offset.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow + 100f)) {
                        layer.setProperties(PropertyFactory.iconTranslate(arrayOf(0f, value)))
                    }
                }
                launch {
                    opacity.animateTo(1f, tween(FADE_MS)) { layer.setProperties(PropertyFactory.iconOpacity(value)) }
                }
            }
        } finally {
            if (state.loadedStyle?.style === style) layer.setProperties(PropertyFactory.iconTranslate(arrayOf(0f, 0f)), PropertyFactory.iconOpacity(1f))
        }
    }
}

private fun Style.showContextPin(point: Coordinates): SymbolLayer {
    val geometry = Point.fromLngLat(point.lng, point.lat)
    getSourceAs<GeoJsonSource>(PIN_SOURCE)?.setGeoJson(geometry) ?: addSource(GeoJsonSource(PIN_SOURCE, geometry))
    removeLayer(PIN_LAYER)
    return SymbolLayer(PIN_LAYER, PIN_SOURCE).withProperties(
        PropertyFactory.iconImage(PIN_IMAGE),
        PropertyFactory.iconAnchor(Property.ICON_ANCHOR_BOTTOM),
        PropertyFactory.iconOffset(arrayOf(0f, PIN_TIP_OFFSET)),
        PropertyFactory.iconAllowOverlap(true),
        PropertyFactory.iconIgnorePlacement(true),
    ).also(::addLayer)
}
