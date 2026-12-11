package app.parchment.components.library.libraryimport

import app.parchment.lib.libraryimport.ImportEntry
import app.parchment.lib.libraryimport.ImportList
import app.parchment.lib.libraryimport.ImportStatus
import app.parchment.lib.libraryimport.ImportedPlace
import app.parchment.lib.libraryimport.LabeledEntry
import app.parchment.lib.libraryimport.ResolvedCandidate

/** `--es preview import-reading|import-review|import-done`: the import held on one step for screenshots. */
internal fun LibraryImportModel.applyPreview(name: String) {
    fun entries(key: String, names: List<String>) = names.mapIndexed { i, n -> ImportEntry("$key#$i", n) }
    val lists = listOf(
        ImportList("want", "Want to go", ImportList.Kind.List, entries("want", listOf("Katz's Delicatessen", "Veselka", "Russ & Daughters", "Joe's Pizza", "Dropped pin"))),
        ImportList("starred", "", ImportList.Kind.Starred, entries("starred", listOf("Time Out Market", "Miradouro", "Pastéis de Belém"))),
        ImportList("coffee", "Coffee in Lisbon", ImportList.Kind.List, entries("coffee", listOf("Fábrica", "Copenhagen Coffee Lab"))),
    )
    val statuses = listOf(ImportStatus.Matched, ImportStatus.Guessed, ImportStatus.Matched, ImportStatus.Missing, ImportStatus.Located)
    val resolved = lists.flatMap { it.entries }.mapIndexed { i, entry ->
        val status = statuses[i % statuses.size]
        ResolvedCandidate(entry.key, status, if (status == ImportStatus.Missing) null else ImportedPlace(mapOf("osm" to "node/$i"), entry.name, lat = 40.72, lng = -73.99))
    }
    val labeled = listOf(LabeledEntry(ImportEntry("home", "Home", 35.22, -80.84), LabeledEntry.Label.Home))
    when (name) {
        "import-reading" -> applyPreview(LibraryImportModel.Step.Reading, LibraryImportModel.Progress(7, 10))
        "import-review" -> applyPreview(LibraryImportModel.Step.Review, lists = lists, labeled = labeled, resolved = resolved)
        "import-done" -> applyPreview(
            LibraryImportModel.Step.Done, lists = lists, resolved = resolved,
            result = LibraryImportModel.Result(lists = 2, places = 7, alreadySaved = 1, notFound = 2, frequents = 1),
            unmapped = listOf(LibraryImportModel.UnmappedPlace("a", "Dropped pin", 40.72, -73.99), LibraryImportModel.UnmappedPlace("b", "Copenhagen Coffee Lab", 38.71, -9.14)),
        )
    }
}
