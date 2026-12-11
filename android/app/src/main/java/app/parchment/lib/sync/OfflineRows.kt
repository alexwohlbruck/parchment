package app.parchment.lib.sync

// The web's lib/sync/offline-rows.ts.

/** A fresh server list, with the rows created offline that it doesn't have yet kept in front. */
fun <T> keepOfflineRows(current: List<T>, next: List<T>, id: (T) -> String): List<T> {
    val nextIds = next.mapTo(HashSet(), id)
    return current.filter { isOfflineId(id(it)) && id(it) !in nextIds } + next
}

/** Swaps an offline-created row for the server's, dropping any copy of it a replayed create already added. */
fun <T> replaceOfflineRow(rows: List<T>, oldId: String, row: T, id: (T) -> String): List<T> {
    val rest = rows.filter { id(it) != id(row) }.toMutableList()
    val index = rest.indexOfFirst { id(it) == oldId }
    if (index == -1) return listOf(row) + rest
    rest[index] = row
    return rest
}
