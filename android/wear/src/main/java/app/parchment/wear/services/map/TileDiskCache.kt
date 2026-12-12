package app.parchment.wear.services.map

import app.parchment.lib.map.SizedLru
import java.io.File

/**
 * Encoded tiles on disk (31i *On the watch*): a 64 MB LRU in the caches directory keyed `version/variant/scale/z/x/y`,
 * A tile kept under an older version stands in while the current one loads.
 */
class TileDiskCache(private val root: File, maxBytes: Long = MAX_BYTES) {
    private val lru = SizedLru<String>(maxBytes) { key -> file(key).delete() }

    init {
        root.mkdirs()
        root.walkTopDown().filter { it.isFile && it.extension == TILE_EXT }.sortedBy { it.lastModified() }.forEach {
            lru.put(it.relativeTo(root).path.removeSuffix(".$TILE_EXT"), it.length())
        }
    }

    fun read(key: String): ByteArray? = file(key).takeIf { it.exists() }?.let { f ->
        lru.touch(key)
        runCatching { f.readBytes() }.getOrNull()
    }

    /** The same tile under any version but [current], newest first. */
    fun readStale(current: String, stem: String): ByteArray? = root.listFiles().orEmpty()
        .filter { it.isDirectory && it.name != current }
        .sortedByDescending { it.lastModified() }
        .firstNotNullOfOrNull { dir -> File(dir, "$stem.$TILE_EXT").takeIf { it.exists() }?.readBytes() }

    fun write(key: String, bytes: ByteArray) {
        val f = file(key)
        f.parentFile?.mkdirs()
        val temp = File(f.parentFile, "${f.name}.tmp")
        temp.writeBytes(bytes)
        temp.renameTo(f)
        lru.put(key, bytes.size.toLong())
    }

    fun has(key: String): Boolean = lru.touch(key)

    fun clear() {
        lru.clear()
        root.deleteRecursively()
        root.mkdirs()
    }

    private fun file(key: String) = File(root, "$key.$TILE_EXT")

    private companion object {
        const val MAX_BYTES = 64L * 1024 * 1024
        const val TILE_EXT = "tile"
    }
}
