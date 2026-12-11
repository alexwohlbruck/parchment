package app.parchment.stores.library

import app.parchment.lib.layers.LayerDraft
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The preview's source (without `id`) and layer, under the preview ids. */
data class LayerPreview(val source: JsonObject, val layer: JsonObject)

/** `useLayerPreview`: the layer editor's draft as the map should draw it, and what the engine said when it couldn't. */
class LayerPreviewStore {
    private val _preview = MutableStateFlow<LayerPreview?>(null)
    val preview: StateFlow<LayerPreview?> = _preview.asStateFlow()

    /** The engine's message for a draft it rejected; the last good preview stays. */
    val error = MutableStateFlow<String?>(null)

    /** A draft that fails validation (a missing name aside) draws nothing. */
    fun show(draft: LayerDraft?) {
        if (draft == null || draft.issues().any { it.field != "name" }) {
            _preview.value = null
            return
        }
        val layer = draft.configuration().toMutableMap()
        layer["id"] = JsonPrimitive(LAYER_ID)
        layer["source"] = JsonPrimitive(SOURCE_ID)
        _preview.value = LayerPreview(JsonObject(draft.sourceSpec() - "id"), JsonObject(layer))
    }

    fun clear() {
        _preview.value = null
        error.value = null
    }

    companion object {
        const val LAYER_ID = "layer-editor-preview"
        const val SOURCE_ID = "layer-editor-preview-source"
    }
}
