package app.parchment.lib.library

import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortTest {
    private val items = listOf(
        LibrarySortable("Bravo", "2026-01-02", "2026-03-01"),
        LibrarySortable("alpha", "2026-01-03", "2026-02-01"),
        LibrarySortable(null, "2026-01-01", "2026-04-01"),
    )

    @Test fun `sorts by name with missing names first`() {
        val sorted = sortItems(items, LIBRARY_COMPARATORS.getValue(LibrarySortField.Name), SortOrder.Asc)
        assertEquals(listOf(null, "alpha", "Bravo"), sorted.map { it.name })
    }

    @Test fun `sorts dates newest first when descending`() {
        val sorted = sortItems(items, LIBRARY_COMPARATORS.getValue(LibrarySortField.UpdatedAt), SortOrder.Desc)
        assertEquals(listOf("2026-04-01", "2026-03-01", "2026-02-01"), sorted.map { it.updatedAt })
    }

    @Test fun `leaves the input untouched`() {
        val before = items.toList()
        sortItems(items, LIBRARY_COMPARATORS.getValue(LibrarySortField.CreatedAt), SortOrder.Asc)
        assertEquals(before, items)
    }

    @Test fun `flips the order when the same field is picked again`() {
        assertEquals(
            LibrarySort(LibrarySortField.Name, SortOrder.Desc),
            nextSort(LibrarySort(LibrarySortField.Name, SortOrder.Asc), LibrarySortField.Name),
        )
    }

    @Test fun `starts names A–Z and everything else newest first`() {
        assertEquals(
            LibrarySort(LibrarySortField.Name, SortOrder.Asc),
            nextSort(LibrarySort(LibrarySortField.UpdatedAt, SortOrder.Desc), LibrarySortField.Name),
        )
        assertEquals(
            LibrarySort(LibrarySortField.CreatedAt, SortOrder.Desc),
            nextSort(LibrarySort(LibrarySortField.Name, SortOrder.Asc), LibrarySortField.CreatedAt),
        )
    }
}
