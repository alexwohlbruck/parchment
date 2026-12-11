package app.parchment.services.map

import app.parchment.lib.mapstyle.StyleManifest
import java.io.File
import java.io.IOException
import java.io.OutputStream

/**
 * Styles downloaded since the build, in [root]. A file only appears under its name once fully
 * written, and the manifest naming it is swapped in last, so a reader never sees half a refresh.
 */
class StyleCache(private val root: File) {
    private val filesDir = File(root, "files")
    private val manifestFile = File(root, "manifest.json")
    private val etagFile = File(root, "manifest.etag")

    fun manifestText(): String? = manifestFile.takeIf { it.isFile }?.readText()

    fun manifest(): StyleManifest? = manifestText()?.let(StyleManifest::parse)

    fun etag(): String? = etagFile.takeIf { it.isFile }?.readText()?.ifBlank { null }

    fun file(name: String): File? = File(filesDir, name).takeIf { it.isFile }

    fun put(name: String, write: (OutputStream) -> Unit) {
        filesDir.mkdirs()
        replace(File(filesDir, name)) { it.outputStream().use(write) }
    }

    /** Makes [manifestText] current, then drops files that neither it nor the one it replaces names. */
    fun commit(manifestText: String, etag: String?) {
        val previous = manifest()
        val manifest = StyleManifest.parse(manifestText) ?: throw IOException("Unsupported style manifest")
        root.mkdirs()
        replace(manifestFile) { it.writeText(manifestText) }
        replace(etagFile) { it.writeText(etag.orEmpty()) }
        val keep = manifest.allFiles + previous?.allFiles.orEmpty()
        filesDir.listFiles()?.filter { it.name !in keep }?.forEach { it.delete() }
    }

    private fun replace(target: File, write: (File) -> Unit) {
        val partial = File(target.parentFile, "${target.name}.part")
        try {
            write(partial)
        } catch (e: Exception) {
            partial.delete()
            throw e
        }
        if (!partial.renameTo(target)) {
            partial.delete()
            throw IOException("Couldn't write ${target.name}")
        }
    }
}
