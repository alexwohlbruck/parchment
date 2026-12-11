package app.parchment.services.library

import android.content.Context
import android.content.Intent
import app.parchment.AppContainer
import app.parchment.lib.canvas.CanvasBody
import app.parchment.lib.canvas.addImport
import app.parchment.lib.canvas.bodyWithMarks
import app.parchment.lib.geofile.GeoImportError
import app.parchment.lib.geofile.baseName
import app.parchment.router.Route
import kotlinx.coroutines.launch

/** A GPX, KML, KMZ or GeoJSON file opened from another app: imported through 17's reader into a new canvas named after it. */
object MapFileOpener {
    fun accepts(intent: Intent): Boolean = intent.action == Intent.ACTION_VIEW && intent.data?.scheme in setOf("content", "file")

    fun open(context: Context, intent: Intent, container: AppContainer) {
        val uri = intent.data ?: return
        val t = container.strings
        if (!container.authStore.signedIn.value) return container.historyStore.error(t.t("platform.files.signIn"))
        container.scope.launch {
            runCatching { readGeoFile(context, uri) }
                .onSuccess { result ->
                    val name = baseName(result.filename)
                    val body = addImport(CanvasBody(bodyWithMarks(emptyList())), name, result.collection, result.format.id, null).first
                    container.canvasesStore.createWith(CanvasDraft(name), body.json)?.let { container.incomingRoute.value = Route.CanvasEditor(it.id) }
                }
                .onFailure { e -> container.historyStore.error(t.t("canvases.import.errors.${(e as? GeoImportError)?.key ?: "failed"}")) }
        }
    }
}
