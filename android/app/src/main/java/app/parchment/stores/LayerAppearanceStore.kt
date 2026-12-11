package app.parchment.stores

import androidx.datastore.preferences.core.stringPreferencesKey
import app.parchment.lib.layers.LayerAppearance
import app.parchment.lib.layers.LayerAppearanceCatalog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Which appearance each built-in layer shows, kept across launches, and the child groups that follow from it. */
class LayerAppearanceStore(storage: PreferenceStorage, private val layers: LayersStore) {
    private val stored = storage.json(CHOSEN, emptyMap<String, String>())
    val chosen: StateFlow<Map<String, String>> = stored.flow

    private val _catalog = MutableStateFlow(LayerAppearanceCatalog())

    /** From the style export's `controls.json`; empty until a style loads. */
    val catalog: StateFlow<LayerAppearanceCatalog> = _catalog.asStateFlow()

    fun useCatalog(catalog: LayerAppearanceCatalog) {
        if (catalog == _catalog.value) return
        _catalog.value = catalog
        applyAll()
    }

    fun appearanceOf(groupId: String): LayerAppearance? = _catalog.value.resolve(groupId, stored.value[groupId])

    fun setAppearance(groupId: String, appearanceId: String) {
        stored.value += (groupId to appearanceId)
        apply(groupId)
    }

    /** Takes the account's choices; an id the loaded catalog doesn't offer for its group is left out (`adopt`). */
    fun adopt(chosen: Map<String, String>) {
        val catalog = _catalog.value
        stored.value = chosen.filter { (group, appearance) -> catalog.groups.isEmpty() || catalog.of(group).any { it.id == appearance } }
        applyAll()
    }

    /** The built-in group's one switch: the cascade, then its appearance's children. [persist] false keeps it to this session. */
    fun setLayerVisible(groupId: String, visible: Boolean, persist: Boolean = true) {
        if (persist) layers.setGroupVisible(groupId, visible) else layers.previewGroupVisible(groupId, visible)
        apply(groupId)
    }

    /** Brings a layer's child groups in line with its switch and its appearance. */
    private fun apply(groupId: String) {
        val layer = layers.library.value.group(groupId) ?: return
        val appearance = appearanceOf(groupId) ?: return
        for ((childId, visible) in _catalog.value.groupVisibility(groupId, layer.visible, appearance)) {
            val child = layers.library.value.group(childId) ?: continue
            if (child.visible == visible) continue
            if (layers.isPreviewed(groupId)) layers.previewGroupVisible(childId, visible) else layers.setGroupVisible(childId, visible)
        }
    }

    private fun applyAll() = _catalog.value.groups.keys.forEach(::apply)

    private companion object {
        val CHOSEN = stringPreferencesKey("layer-appearances")
    }
}
