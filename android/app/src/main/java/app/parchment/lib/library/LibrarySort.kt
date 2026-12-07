package app.parchment.lib.library

import app.parchment.lib.time.parseIsoMillis
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import java.text.Collator
import java.time.LocalDate
import java.time.ZoneOffset

// The web's lib/library/library-sort.ts.

enum class SortOrder { Asc, Desc }

/** [Distance] is the Routes tab's own field; its comparator lives with the routes. */
enum class LibrarySortField { Name, CreatedAt, UpdatedAt, Distance }

data class LibrarySort<F>(val by: F, val order: SortOrder)

data class LibrarySortable(val name: String?, val createdAt: String, val updatedAt: String)

fun Collection.sortable() = LibrarySortable(name, createdAt, updatedAt)

fun Bookmark.sortable() = LibrarySortable(name, createdAt, updatedAt)

private val collator: Collator = Collator.getInstance()

/** JavaScript's `String.localeCompare`, in the device's locale. */
fun localeCompare(a: String, b: String): Int = collator.compare(a, b)

/** `new Date(value).getTime()` for an ISO instant or a bare date; 0 when it won't parse. */
fun libraryTime(value: String): Long =
    parseIsoMillis(value)
        ?: runCatching { LocalDate.parse(value).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        ?: 0L

val LIBRARY_COMPARATORS: Map<LibrarySortField, Comparator<LibrarySortable>> = mapOf(
    LibrarySortField.Name to Comparator { a, b -> localeCompare(a.name.orEmpty(), b.name.orEmpty()) },
    LibrarySortField.CreatedAt to Comparator { a, b -> libraryTime(a.createdAt).compareTo(libraryTime(b.createdAt)) },
    LibrarySortField.UpdatedAt to Comparator { a, b -> libraryTime(a.updatedAt).compareTo(libraryTime(b.updatedAt)) },
)

/** [field]'s comparator over any row that [sortable] reads the keys from. */
fun <T> libraryComparator(field: LibrarySortField, sortable: (T) -> LibrarySortable): Comparator<T> {
    val compare = LIBRARY_COMPARATORS[field] ?: LIBRARY_COMPARATORS.getValue(LibrarySortField.UpdatedAt)
    return Comparator { a, b -> compare.compare(sortable(a), sortable(b)) }
}

fun <T> sortItems(items: List<T>, compare: Comparator<T>, order: SortOrder): List<T> =
    items.sortedWith(if (order == SortOrder.Asc) compare else compare.reversed())

/** Picking the current field flips its order; a new field starts A–Z for names, newest first otherwise. */
fun <F> nextSort(current: LibrarySort<F>, field: F): LibrarySort<F> {
    if (current.by == field) {
        return LibrarySort(field, if (current.order == SortOrder.Asc) SortOrder.Desc else SortOrder.Asc)
    }
    return LibrarySort(field, if (field == LibrarySortField.Name) SortOrder.Asc else SortOrder.Desc)
}
