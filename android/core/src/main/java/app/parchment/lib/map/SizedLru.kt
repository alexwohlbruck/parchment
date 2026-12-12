package app.parchment.lib.map

/** A least-recently-used index bounded by total size, for the watch's tile caches. [evicted] hears every key dropped. */
class SizedLru<K>(private val maxSize: Long, private val evicted: (K) -> Unit = {}) {
    private val entries = LinkedHashMap<K, Long>(16, 0.75f, true)

    var size: Long = 0
        private set

    @Synchronized fun put(key: K, bytes: Long) {
        entries.put(key, bytes)?.let { size -= it }
        size += bytes
        trim()
    }

    @Synchronized fun touch(key: K): Boolean = entries[key] != null

    @Synchronized fun remove(key: K) {
        entries.remove(key)?.let { size -= it }
    }

    @Synchronized fun keys(): List<K> = entries.keys.toList()

    @Synchronized fun clear() {
        entries.clear()
        size = 0
    }

    private fun trim() {
        val iterator = entries.entries.iterator()
        while (size > maxSize && iterator.hasNext()) {
            val (key, bytes) = iterator.next()
            iterator.remove()
            size -= bytes
            evicted(key)
        }
    }
}
