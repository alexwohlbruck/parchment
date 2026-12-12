package app.parchment.wear.stores

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** The phone's snapshots and avatars by key (*Map rendering*): the last [MAX_IMAGES] on disk, decoded once into memory. */
class ImageStore(private val dir: File) {
    private val decoded = LruCache<String, Bitmap>(MEMORY_IMAGES)
    private val _versions = MutableStateFlow(dir.listFiles().orEmpty().associate { it.nameWithoutExtension to it.lastModified() })
    /** Each image's last write, so a screen redraws when the phone sends a newer one. */
    val versions: StateFlow<Map<String, Long>> = _versions.asStateFlow()

    fun has(key: String) = safe(key) in _versions.value

    fun version(key: String): Long? = _versions.value[safe(key)]

    suspend fun save(key: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val file = file(key)
        File(file.path + ".part").apply { writeBytes(bytes) }.renameTo(file)
        decoded.remove(key)
        evict()
        _versions.update { it + (safe(key) to file.lastModified()) }
    }

    suspend fun bitmap(key: String): Bitmap? {
        decoded.get(key)?.let { return it }
        val bitmap = withContext(Dispatchers.IO) { file(key).takeIf { it.exists() }?.let { BitmapFactory.decodeFile(it.path) } } ?: return null
        decoded.put(key, bitmap)
        return bitmap
    }

    fun clear() {
        dir.deleteRecursively()
        decoded.evictAll()
        _versions.value = emptyMap()
    }

    private fun evict() {
        dir.listFiles { f -> f.extension == "png" }.orEmpty().sortedByDescending { it.lastModified() }.drop(MAX_IMAGES).forEach { stale ->
            stale.delete()
            _versions.update { it - stale.nameWithoutExtension }
        }
    }

    private fun file(key: String) = File(dir, "${safe(key)}.png")

    private fun safe(key: String) = key.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private companion object {
        const val MAX_IMAGES = 20
        const val MEMORY_IMAGES = 6
    }
}
