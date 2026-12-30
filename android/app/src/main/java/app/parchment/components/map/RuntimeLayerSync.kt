package app.parchment.components.map

import android.util.Log
import app.parchment.BuildConfig
import app.parchment.lib.layers.RuntimeLayer
import kotlinx.serialization.json.JsonObject
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.BackgroundLayer

private const val TAG = "RuntimeLayers"

/** The layers and sources the app added to one loaded style, so a change touches only what went stale. */
internal class AddedLayers(val style: Style) {
    private val layers = mutableMapOf<String, RuntimeLayer>()
    private val sources = mutableMapOf<String, JsonObject>()

    /**
     * Brings the style's added layers in line with [wanted]: removes stale layers, then the sources nothing wanted
     * names, then adds what's missing. Each goes below the next wanted layer sharing its anchor, so they keep their
     * order whenever they're added. The imagery always shows, under the style's own bottom layer; [visible] says
     * whether each overlay does. A background stays below it, as the ground where no imagery has loaded.
     */
    fun sync(wanted: RuntimeLayers, visible: (layerId: String) -> Boolean) {
        val imageryIds = wanted.imagery.map { it.id }.toSet()
        val bottom = style.layers.firstOrNull { it.id !in layers && it !is BackgroundLayer }?.id
        val all = wanted.imagery.map { it.copy(below = bottom) } + wanted.overlays
        val byId = all.associateBy { it.id }
        val wantedSources = all.mapNotNull { layer -> layer.source?.let { layer.sourceId to it } }.toMap()

        for ((id, layer) in layers.toList()) {
            if (byId[id] == layer) continue
            style.removeLayer(id)
            layers.remove(id)
        }
        for ((id, source) in sources.toList()) {
            if (wantedSources[id] == source) continue
            style.removeSource(id)
            sources.remove(id)
        }

        val next = mutableMapOf<String?, String>()
        for (layer in all.asReversed()) {
            val below = next[layer.below] ?: layer.below?.takeIf { style.getLayer(it) != null }
            if (layer.id !in layers) {
                layer.source?.takeIf { style.getSource(layer.sourceId) == null }?.let { source ->
                    if (report("source ${layer.sourceId}", style.addSourceFromJson(layer.sourceId, source.toString()).error)) return@let
                    sources[layer.sourceId] = source
                }
                if (report("layer ${layer.id}", style.addLayerFromJson(layer.json(layer.id in imageryIds || visible(layer.id)).toString(), below).error)) continue
                layers[layer.id] = layer
            }
            next[layer.below] = layer.id
        }
    }

    /** True on an error, which in a debug build means the exported JSON doesn't parse in Native. */
    private fun report(what: String, error: String?): Boolean {
        if (error == null) return false
        Log.e(TAG, "Couldn't add $what: $error")
        check(!BuildConfig.DEBUG) { "Couldn't add $what: $error" }
        return true
    }
}
