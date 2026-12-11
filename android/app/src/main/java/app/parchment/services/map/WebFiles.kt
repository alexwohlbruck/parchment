package app.parchment.services.map

import android.content.res.AssetManager
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream

/** A web-origin file available on the device. [length] is -1 when unknown without reading it. */
class WebFile(val length: Long, val open: () -> InputStream)

/** Files the web origin serves, by path below it (`styles/v1/…`, `fonts/…`), that the app has locally. */
fun interface WebFiles {
    fun find(path: String): WebFile?
}

fun File.toWebFile() = WebFile(length()) { inputStream() }

/** The copy of the web's styles, fonts and globe relief bundled under `assets/web` by `bundleMapStyles`. */
class BundledWebFiles(private val assets: AssetManager) : WebFiles {
    override fun find(path: String): WebFile? {
        val asset = "web/$path"
        return try {
            // Only uncompressed assets have a descriptor, and with it a length.
            assets.openFd(asset).use { WebFile(it.length) { assets.open(asset) } }
        } catch (_: FileNotFoundException) {
            try {
                assets.open(asset).close()
                WebFile(-1) { assets.open(asset) }
            } catch (_: FileNotFoundException) {
                null
            }
        }
    }
}
