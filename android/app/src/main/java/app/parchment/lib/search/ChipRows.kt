package app.parchment.lib.search

// The web's lib/command/chip-rows.ts.

/** Deals chips alternately into two rows, so the leading ones lead both; two or fewer stay one row. */
fun <T> chipRows(items: List<T>): List<List<T>> {
    if (items.size <= 2) return listOf(items)
    return listOf(items.filterIndexed { i, _ -> i % 2 == 0 }, items.filterIndexed { i, _ -> i % 2 == 1 })
}
