package app.parchment.wear.services.map

import android.content.Context
import android.net.Uri
import app.parchment.lib.api.ServerPreset
import app.parchment.lib.mapstyle.resolvePlaceholders
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The one style the watch draws, `watch-mono` (31i), bundled with the app. It is written out with its origins filled
 * in, so the map and the offline regions load the same `file://` URL.
 */
class WatchMapStyle(private val context: Context) {
    private val file = File(context.filesDir, "map/style.json")
    private val lock = Mutex()
    private var writtenFor: String? = null

    /** The style's URL with tiles through [server]'s proxy and glyphs from its web origin. */
    suspend fun url(server: String): String = lock.withLock {
        if (writtenFor != server || !file.exists()) withContext(Dispatchers.IO) {
            val bundled = context.assets.open(ASSET).use { it.reader().readText() }
            file.parentFile?.mkdirs()
            file.writeText(resolvePlaceholders(bundled, server, ServerPreset.webOriginFor(server)))
            writtenFor = server
        }
        Uri.fromFile(file).toString()
    }

    private companion object {
        const val ASSET = "map/watch-mono.json"
    }
}
