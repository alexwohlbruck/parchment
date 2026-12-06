package app.parchment.lib.recents

// The pure list logic of the web's services/recents/recents-blob.service.ts. Lists run oldest to newest, as the blob stores them.

/** Every recents kind keeps the newest 100. */
const val RECENTS_MAX_ENTRIES = 100

/** Keeps the last occurrence of each identity, in the order those last occurrences appear: a newer duplicate wins position and payload. */
fun <T> dedupeByIdentity(entries: List<T>, identityOf: (T) -> String): List<T> {
    val lastIndex = HashMap<String, Int>()
    entries.forEachIndexed { index, entry -> lastIndex[identityOf(entry)] = index }
    return entries.filterIndexed { index, entry -> lastIndex[identityOf(entry)] == index }
}

/** The newest [maxEntries]. */
fun <T> capRecents(entries: List<T>, maxEntries: Int = RECENTS_MAX_ENTRIES): List<T> =
    if (entries.size > maxEntries) entries.takeLast(maxEntries) else entries

/** The server's list merged with entries recorded locally before it arrived; local entries are newer and win collisions. */
fun <T> mergeRecents(
    server: List<T>,
    local: List<T>,
    identityOf: (T) -> String,
    maxEntries: Int = RECENTS_MAX_ENTRIES,
): List<T> = capRecents(dedupeByIdentity(server + local, identityOf), maxEntries)

/** [entries] with [item] recorded as the newest, replacing any entry of the same identity. */
fun <T> recordRecent(
    entries: List<T>,
    item: T,
    identityOf: (T) -> String,
    maxEntries: Int = RECENTS_MAX_ENTRIES,
): List<T> {
    val id = identityOf(item)
    return capRecents(entries.filter { identityOf(it) != id } + item, maxEntries)
}
