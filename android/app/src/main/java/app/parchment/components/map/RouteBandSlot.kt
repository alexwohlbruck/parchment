package app.parchment.components.map

import app.parchment.lib.layers.Before
import app.parchment.lib.layers.SlotLayer
import app.parchment.lib.layers.aboveTransitBefore
import app.parchment.lib.layers.routeBandLift
import java.util.WeakHashMap
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.Layer
import org.maplibre.android.style.layers.SymbolLayer

/** Each style's `route` slot layers, which Native layers can't mark with metadata. */
private val routeBands = WeakHashMap<Style, MutableSet<String>>()

private fun Style.band(): MutableSet<String> = routeBands.getOrPut(this) { linkedSetOf() }.apply { retainAll { getLayer(it) != null } }

private fun Style.slotLayers() = layers.map { SlotLayer(it.id, it is SymbolLayer) }

private fun Style.addBefore(layer: Layer, before: Before) {
    val id = before.id
    if (id != null && getLayer(id) != null) addLayerBelow(layer, id) else addLayer(layer)
}

/** Adds [layer] to the `route` slot above the transit network; false when no network is drawn, so the slot anchor holds. */
internal fun Style.addInRouteBand(layer: Layer): Boolean {
    val band = band()
    band += layer.id
    val before = aboveTransitBefore(slotLayers(), band) ?: return false
    addBefore(layer, before)
    return true
}

/** `routeBandLift`: puts the `route` slot's layers back over ribbons that mounted after them. */
internal fun Style.liftRouteBand() {
    val band = band().takeIf { it.isNotEmpty() } ?: return
    val (ids, before) = routeBandLift(slotLayers(), band) ?: return
    for (id in ids) {
        val layer = getLayer(id) ?: continue
        removeLayer(layer)
        addBefore(layer, before)
    }
}
