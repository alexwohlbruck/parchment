package app.parchment.components.library.libraryimport

import app.parchment.lib.api.ApiClient
import app.parchment.lib.libraryimport.ImportList
import app.parchment.lib.libraryimport.ImportedPlace
import app.parchment.lib.libraryimport.LabeledEntry
import app.parchment.lib.libraryimport.LatLng
import app.parchment.lib.libraryimport.ListCounts
import app.parchment.services.library.LibraryImportService
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections

/** A Takeout zip and an Apple Maps guide run through the import against recorded server answers. */
class LibraryImportModelTest {
    private fun resource(name: String) = javaClass.getResourceAsStream("/library-import/$name")!!.readBytes()
    private val answers = Json.parseToJsonElement(resource("resolve-answers.json").decodeToString()).jsonObject["answers"]!!.jsonObject
    private val bodies: MutableList<JsonObject> = Collections.synchronizedList(mutableListOf())
    private var guideStatus = 200

    private val server = MockWebServer().apply {
        dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.url.encodedPath
                if (path.endsWith("library/import/apple-guide")) {
                    return if (guideStatus == 200) json(resource("apple-guide.json").decodeToString()) else MockResponse(code = guideStatus, body = """{"message":"Not a guide"}""")
                }
                val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject.also(bodies::add)
                val keys = body["places"]!!.jsonArray.map { it.jsonObject["key"]!!.jsonPrimitive.content }
                return json(JsonArray(keys.map { answers[it] ?: JsonObject(mapOf("key" to JsonPrimitive(it), "status" to JsonPrimitive("missing"))) }).toString())
            }
        }
        start()
    }

    private fun json(body: String) = MockResponse(code = 200, body = body, headers = okhttp3.Headers.headersOf("Content-Type", "application/json"))

    private val saved = mutableListOf<Pair<String, List<ImportedPlace>>>()
    private val writer = object : ImportWriter {
        override suspend fun saveList(name: String, places: List<ImportedPlace>, scheme: String): Pair<Int, Int> {
            saved += name to places
            return places.size - 1 to 1
        }

        override suspend fun saveFrequents(labeled: List<LabeledEntry>) = labeled.size
        override suspend fun refresh() {}
    }

    private val model = LibraryImportModel(
        LibraryImportService(ApiClient(server.url("/").toString()) { null }),
        writer,
        listNames = { if (it.kind == ImportList.Kind.Starred) "Starred places" else it.name },
        mapCenter = { LatLng(40.73, -73.99) },
    )

    @After
    fun stop() = server.close()

    @Test
    fun readsATakeoutZipIntoListsToReview() = runBlocking {
        model.importGoogleTakeout(listOf("takeout.zip" to resource("takeout.zip")))
        assertEquals(LibraryImportModel.Step.Review, model.step)
        assertNull(model.failure)
        assertEquals(listOf("Want to go", "Starred places"), model.lists.map(model::listName))
        assertEquals(ListCounts(3, 2, 1, 0), model.counts(model.lists[0]))
        assertEquals(ListCounts(3, 2, 0, 1), model.counts(model.lists[1]))
        assertEquals(1, model.selectedGuessed)
        assertEquals(LibraryImportModel.Progress(6, 6), model.progress)
        assertTrue(bodies.all { it["near"] != null })
        assertEquals(6, bodies.sumOf { it["places"]!!.jsonArray.size })
    }

    @Test
    fun savesTheChosenListsAndOffersNotesForSpotsOnly() = runBlocking {
        model.importGoogleTakeout(listOf("takeout.zip" to resource("takeout.zip")))
        model.save()
        assertEquals(LibraryImportModel.Step.Done, model.step)
        assertEquals(listOf("Want to go", "Starred places"), saved.map { it.first })
        assertEquals(LibraryImportModel.Result(lists = 2, places = 3, alreadySaved = 2, notFound = 1, frequents = 2), model.result)
        // The dropped pin was a spot to begin with; the starred place at 0,0 was placed by the server, so it can be noted.
        assertEquals(listOf("Pin at 0,0"), model.unmapped.map { it.name })
    }

    @Test
    fun saysWhenATakeoutHasNoSavedPlacesOrCannotBeRead() = runBlocking {
        model.importGoogleTakeout(listOf("Reviews.json" to """{"type":"FeatureCollection","features":[]}""".toByteArray()))
        assertEquals(LibraryImportModel.Failure.Empty, model.failure)
        model.importGoogleTakeout(listOf("takeout.zip" to "broken".toByteArray()))
        assertEquals(LibraryImportModel.Failure.Unreadable, model.failure)
        assertEquals(LibraryImportModel.Step.Pick, model.step)
    }

    @Test
    fun readsAnAppleGuideThroughTheServer() = runBlocking {
        model.importAppleGuide("https://guides.apple.com/?ug=abc")
        assertEquals(LibraryImportModel.Step.Review, model.step)
        assertEquals(listOf("Lisbon weekend"), model.lists.map(model::listName))
        assertEquals(ListCounts(3, 2, 0, 1), model.counts(model.lists[0]))
    }

    @Test
    fun callsARefusedGuideLinkABadLink() = runBlocking {
        guideStatus = 400
        model.importAppleGuide("https://example.com")
        assertEquals(LibraryImportModel.Failure.BadLink, model.failure)
    }

    @Test
    fun summarisesWhatWasImported() {
        val t = { key: String, args: Map<String, Any?>, count: Int? -> "$key:${args["count"] ?: ""}" }
        assertEquals("libraryImport.done.places:4", importHeadline(LibraryImportModel.Result(lists = 2, places = 3, frequents = 1), t))
        assertEquals("libraryImport.done.nothingNew:", importHeadline(LibraryImportModel.Result(alreadySaved = 2), t))
        assertEquals("libraryImport.done.lists:1 · libraryImport.done.notFound:2", importDetails(LibraryImportModel.Result(lists = 1, places = 3, notFound = 2), t))
        assertNull(importDetails(LibraryImportModel.Result(), t))
        val tally = noteTally(listOf(LibraryImportService.NoteOutcome.Noted, LibraryImportService.NoteOutcome.Mapped, LibraryImportService.NoteOutcome.Noted), t)
        assertEquals("libraryImport.notes.outcomes.noted:2 · libraryImport.notes.outcomes.mapped:1", tally)
    }
}
