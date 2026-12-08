package app.parchment.components.map

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.lib.canvas.buildCanvasesProjection
import app.parchment.lib.canvas.openCanvasBody
import app.parchment.lib.canvas.render.RenderableCanvas

/** Draws every switched-on canvas over the basemap, the last switched on on top, unless the master switch is off. */
@Composable
fun CanvasMapSession(map: MapCanvasState) {
    val container = LocalAppContainer.current
    val store = container.canvasesStore
    val canvases by store.canvases.collectAsStateWithLifecycle()
    val activeIds by store.activeIds.collectAsStateWithLifecycle()
    val editingId by store.editingId.collectAsStateWithLifecycle()
    val groups by container.layersStore.groupVisibility.collectAsStateWithLifecycle()
    LaunchedEffect(canvases, activeIds, editingId, groups) {
        val projection = buildCanvasesProjection(canvases, activeIds, editingId, groups)
        val byId = canvases.associateBy { it.id }
        val drawn = projection?.visibleIds.orEmpty().mapNotNull { byId[it] }.map { RenderableCanvas(it.id, openCanvasBody(it.body)) }
        map.drawCanvases(CanvasRenderKey.MAP, drawn)
    }
}
