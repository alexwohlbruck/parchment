package app.parchment.services.offline

import android.content.Context
import android.os.storage.StorageManager
import app.parchment.types.OfflinePackageKind
import app.parchment.types.OfflinePart
import java.io.File
import java.util.UUID

/** Each area's region styles and packages under `noBackupFilesDir/offline/<area id>/`, and the glyphs saved once per device. */
class OfflineFiles(val root: File, private val freeSpace: () -> Long = { root.usableSpace }) {
    fun directory(area: String) = File(root, area)
    fun style(area: String, part: OfflinePart) = File(directory(area), "${part.id}.style.json")
    fun pkg(area: String, kind: OfflinePackageKind) = File(directory(area), "${kind.id}.json")
    val glyphs: File get() = File(root, "glyphs")

    /** Written beside the target and moved into place, so a half-written file is never read. */
    fun write(target: File, write: (File) -> Unit) {
        target.parentFile?.mkdirs()
        val temporary = File(target.parentFile, ".${UUID.randomUUID()}.tmp")
        try {
            write(temporary)
            if (!temporary.renameTo(target)) {
                target.delete()
                check(temporary.renameTo(target)) { "Couldn't move ${target.name} into place" }
            }
        } finally {
            temporary.delete()
        }
    }

    fun writeText(target: File, text: String) = write(target) { it.writeText(text) }

    fun removeArea(area: String) = directory(area).deleteRecursively()

    /** Space the system will free up for something the user asked for. */
    fun freeBytes(): Long = freeSpace()

    companion object {
        fun create(context: Context): OfflineFiles {
            val root = File(context.noBackupFilesDir, "offline")
            val storage = context.getSystemService(StorageManager::class.java)
            return OfflineFiles(root) {
                runCatching { storage.getAllocatableBytes(storage.getUuidForPath(context.noBackupFilesDir)) }.getOrDefault(root.usableSpace)
            }
        }
    }
}
