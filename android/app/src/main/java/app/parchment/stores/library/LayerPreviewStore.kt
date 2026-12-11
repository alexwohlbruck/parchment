package app.parchment.stores.library

import app.parchment.lib.layers.LayerDraft
import app.parchment.lib.layers.sourceDataKey
import app.parchment.services.layers.LayerBoundsService
import app.parchment.types.GeometryBounds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** The preview's source (without `id`) and layer, under the preview ids. */
data class LayerPreview(val source: JsonObject, val layer: JsonObject)

/** `useLayerPreview`: the layer editor's draft as the map should draw it, and what the engine said when it couldn't. */
class LayerPreviewStore(private val scope: CoroutineScope, private val bounds: LayerBoundsService) {
    private val _preview = MutableStateFlow<LayerPreview?>(null)
    val preview: StateFlow<LayerPreview?> = _preview.asStateFlow()

    /** The engine's message for a draft it rejected; the last good preview stays. */
    val error = MutableStateFlow<String?>(null)

    /** The saved layer being edited, hidden from the map while its draft draws in its place. */
    private val _hiddenLayerId = MutableStateFlow<String?>(null)
    val hiddenLayerId: StateFlow<String?> = _hiddenLayerId.asStateFlow()

    /** Where the map should fly: a new source's data, once. */
    private val _fits = MutableSharedFlow<GeometryBounds>(extraBufferCapacity = 1)
    val fits: SharedFlow<GeometryBounds> = _fits

    private val fitted = mutableSetOf<String>()
    private var fitting: Job? = null
    private var currentKey: String? = null

    /** A draft that fails validation (a missing name aside) draws nothing. The first time a source draws, the map flies to it. */
    fun show(draft: LayerDraft?, hiding: String? = null) {
        _hiddenLayerId.value = if (draft == null) null else hiding
        if (draft == null || draft.issues().any { it.field != "name" }) {
            _preview.value = null
            currentKey = null
            return
        }
        fitToData(draft)
        val layer = draft.configuration().toMutableMap()
        layer["id"] = JsonPrimitive(LAYER_ID)
        layer["source"] = JsonPrimitive(SOURCE_ID)
        _preview.value = LayerPreview(JsonObject(draft.sourceSpec() - "id"), JsonObject(layer))
    }

    fun clear() {
        _preview.value = null
        error.value = null
        _hiddenLayerId.value = null
        currentKey = null
        fitting?.cancel()
        fitted.clear()
    }

    /** Skipped when the draft moved on or the preview went off while fetching. */
    private fun fitToData(draft: LayerDraft) {
        val key = sourceDataKey(draft.source)
        currentKey = key
        if (!fitted.add(key)) return
        fitting?.cancel()
        val spec = draft.sourceSpec()
        fitting = scope.launch {
            val found = bounds.bounds(spec) ?: return@launch
            if (currentKey == key) _fits.tryEmit(found)
        }
    }

    companion object {
        const val LAYER_ID = "layer-editor-preview"
        const val SOURCE_ID = "layer-editor-preview-source"
    }
}
