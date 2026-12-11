package app.parchment.components.library.libraryimport

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.parchment.lib.api.ApiException
import app.parchment.lib.libraryimport.ImportEntry
import app.parchment.lib.libraryimport.ImportList
import app.parchment.lib.libraryimport.ImportStatus
import app.parchment.lib.libraryimport.ImportedPlace
import app.parchment.lib.libraryimport.LabeledEntry
import app.parchment.lib.libraryimport.LatLng
import app.parchment.lib.libraryimport.ListCounts
import app.parchment.lib.libraryimport.ResolvedCandidate
import app.parchment.lib.libraryimport.countList
import app.parchment.lib.libraryimport.listOrder
import app.parchment.lib.libraryimport.placedCenter
import app.parchment.lib.libraryimport.readGoogleTakeout
import app.parchment.lib.libraryimport.readTakeoutFiles
import app.parchment.lib.libraryimport.resolveOrder
import app.parchment.lib.libraryimport.searchAnchors
import app.parchment.services.library.LibraryImportService
import app.parchment.types.CollectionScheme
import kotlinx.coroutines.CancellationException

/** Where an import saves: the Library stores in the app, a stand-in in tests. */
interface ImportWriter {
    /** Saves the places into the user's collection named [name], made with [scheme] when there is none. */
    suspend fun saveList(name: String, places: List<ImportedPlace>, scheme: String): Pair<Int, Int>

    /** Home and Work only when none is set yet; other labels unless one by that name exists. */
    suspend fun saveFrequents(labeled: List<LabeledEntry>): Int

    suspend fun refresh()
}

/**
 * The web's `useLibraryImport`: saved places read from Google Takeout or an Apple Maps guide link, placed by the server,
 * then saved as collections through [writer].
 */
class LibraryImportModel(
    private val service: LibraryImportService,
    private val writer: ImportWriter,
    private val listNames: (ImportList) -> String,
    private val mapCenter: () -> LatLng,
) {
    enum class Step { Pick, Reading, Review, Saving, Done }
    enum class Failure(val id: String) { Empty("empty"), Unreadable("unreadable"), BadLink("badLink"), Failed("failed") }

    data class Progress(val done: Int = 0, val total: Int = 0)
    data class UnmappedPlace(val key: String, val name: String, val lat: Double, val lng: Double)
    data class Result(val lists: Int = 0, val places: Int = 0, val alreadySaved: Int = 0, val notFound: Int = 0, val frequents: Int = 0)

    var step by mutableStateOf(Step.Pick)
        private set
    var failure by mutableStateOf<Failure?>(null)
        private set
    var progress by mutableStateOf(Progress())
        private set
    var lists by mutableStateOf<List<ImportList>>(emptyList())
        private set
    var labeled by mutableStateOf<List<LabeledEntry>>(emptyList())
        private set
    var resolved by mutableStateOf<Map<String, ResolvedCandidate>>(emptyMap())
        private set
    var selectedLists by mutableStateOf<Set<String>>(emptySet())
    var scheme by mutableStateOf(CollectionScheme.SERVER_KEY)
    var result by mutableStateOf<Result?>(null)
        private set
    var unmapped by mutableStateOf<List<UnmappedPlace>>(emptyList())
        private set
    var noteOutcomes by mutableStateOf<List<LibraryImportService.NoteOutcome>?>(null)
        private set
    var notingPlaces by mutableStateOf(false)
        private set

    fun counts(list: ImportList): ListCounts = countList(list, resolved)

    fun listName(list: ImportList) = listNames(list)

    val selectedGuessed: Int get() = lists.filter { it.key in selectedLists }.sumOf { counts(it).guessed }

    val canSave: Boolean get() = selectedLists.isNotEmpty() || labeled.isNotEmpty()

    fun reset() {
        step = Step.Pick
        failure = null
        lists = emptyList()
        labeled = emptyList()
        resolved = emptyMap()
        result = null
        unmapped = emptyList()
        noteOutcomes = null
    }

    suspend fun importGoogleTakeout(picked: List<Pair<String, ByteArray>>) {
        reset()
        step = Step.Reading
        progress = Progress()
        try {
            val source = readGoogleTakeout(readTakeoutFiles(picked))
            if (source.isEmpty) {
                failure = Failure.Empty
                step = Step.Pick
                return
            }
            lists = source.lists
            labeled = source.labeled
            resolveLists()
            showReview()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failure = Failure.Unreadable
            step = Step.Pick
        }
    }

    suspend fun importAppleGuide(url: String) {
        reset()
        step = Step.Reading
        progress = Progress()
        try {
            val guide = service.appleGuide(url.trim())
            lists = listOf(ImportList("apple:$url", guide.name ?: "", ImportList.Kind.Guide, guide.places.map { ImportEntry(it.key, it.place?.name ?: "") }))
            resolved = guide.places.associateBy { it.key }
            showReview()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure = if ((e as? ApiException)?.status == 400) Failure.BadLink else Failure.Failed
            step = Step.Pick
        }
    }

    private fun showReview() {
        selectedLists = lists.map { it.key }.toSet()
        step = Step.Review
    }

    /** Tries a few of the list's names around each anchor and keeps the one that finds the most. */
    private suspend fun pickAnchor(batch: List<ImportEntry>, everything: List<ImportEntry>): Pair<LatLng, List<ResolvedCandidate>> {
        val sample = batch.take(ANCHOR_SAMPLE)
        var best: Triple<LatLng, List<ResolvedCandidate>, Int>? = null
        for (near in searchAnchors(everything, resolved, mapCenter())) {
            val answers = service.resolve(sample, near)
            val found = answers.count { it.status != ImportStatus.Missing }
            if (best == null || found > best.third) best = Triple(near, answers, found)
            if (found == sample.size) break
        }
        val near = best?.first ?: mapCenter()
        val rest = batch.drop(ANCHOR_SAMPLE)
        return near to best?.second.orEmpty() + if (rest.isEmpty()) emptyList() else service.resolve(rest, near)
    }

    private suspend fun resolveLists() {
        progress = Progress(total = lists.sumOf { it.entries.size })
        val everything = lists.flatMap { it.entries }
        for (list in listOrder(lists)) {
            var anchor: LatLng? = null
            for (batch in resolveOrder(list).chunked(LibraryImportService.RESOLVE_BATCH)) {
                val near = placedCenter(list.entries, resolved) ?: anchor
                val answers = if (near != null || batch.any { it.lat != null }) {
                    service.resolve(batch, near ?: mapCenter())
                } else {
                    pickAnchor(batch, everything).also { anchor = it.first }.second
                }
                resolved = resolved + answers.associateBy { it.key }
                progress = progress.copy(done = progress.done + batch.size)
            }
        }
    }

    suspend fun save() {
        step = Step.Saving
        val chosen = lists.filter { it.key in selectedLists }
        progress = Progress(total = chosen.size)
        var totals = Result()
        try {
            for (list in chosen) {
                val places = list.entries.mapNotNull { resolved[it.key]?.place }
                val (saved, alreadySaved) = if (places.isEmpty()) 0 to 0 else writer.saveList(listName(list), places, scheme)
                totals = totals.copy(
                    lists = totals.lists + if (saved > 0) 1 else 0,
                    places = totals.places + saved,
                    alreadySaved = totals.alreadySaved + alreadySaved,
                    notFound = totals.notFound + counts(list).missing,
                )
                progress = progress.copy(done = progress.done + 1)
            }
            totals = totals.copy(frequents = writer.saveFrequents(labeled))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            failure = Failure.Failed
        }
        runCatching { writer.refresh() }
        result = totals
        unmapped = chosen.flatMap { list ->
            list.entries.mapNotNull { entry ->
                val answer = resolved[entry.key]
                val place = answer?.place
                if (answer?.status == ImportStatus.Located && place != null && !entry.pin) UnmappedPlace(entry.key, place.name, place.lat, place.lng) else null
            }
        }
        step = Step.Done
    }

    suspend fun leaveNotes(places: List<UnmappedPlace>) {
        notingPlaces = true
        noteOutcomes = try {
            service.leaveNotes(places.take(MAX_NOTES).map { Triple(it.name, it.lat, it.lng) })
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            places.map { LibraryImportService.NoteOutcome.Failed }
        }
        notingPlaces = false
    }

    /** Holds one step still, for screenshots (`--es preview import-review`). */
    internal fun applyPreview(step: Step, progress: Progress = Progress(), lists: List<ImportList> = emptyList(), labeled: List<LabeledEntry> = emptyList(),
                              resolved: List<ResolvedCandidate> = emptyList(), result: Result? = null, unmapped: List<UnmappedPlace> = emptyList()) {
        this.step = step
        this.progress = progress
        this.lists = lists
        this.labeled = labeled
        this.resolved = resolved.associateBy { it.key }
        this.result = result
        this.unmapped = unmapped
        selectedLists = lists.map { it.key }.toSet()
    }

    companion object {
        /** Most notes one import may leave, so a big import can't flood an area. */
        const val MAX_NOTES = LibraryImportService.NOTE_BATCH
        private const val ANCHOR_SAMPLE = 5
    }
}
