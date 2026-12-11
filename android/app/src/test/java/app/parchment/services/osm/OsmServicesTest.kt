package app.parchment.services.osm

import app.parchment.lib.api.ApiClient
import app.parchment.lib.notes.NoteTiles
import app.parchment.services.place.PlaceService
import app.parchment.stores.notes.NotesStore
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** The requests the OSM services send: the paths and queries the server's routes expect. */
class OsmServicesTest {
    private val server = MockWebServer()
    private lateinit var api: ApiClient
    private lateinit var account: OsmAccountService

    @Before
    fun start() {
        server.start()
        api = ApiClient(server.url("/").toString().trimEnd('/'))
        account = OsmAccountService(api) { api.baseUrl }
    }

    @After
    fun stop() = server.close()

    @Test
    fun `fetches notes one half-degree tile at a time`() = runBlocking {
        server.enqueue(MockResponse(body = """[{"id":1,"lat":35.2,"lng":-80.8,"status":"open","createdAt":"2026-01-01 00:00:00 UTC"}]"""))
        val store = NotesStore(File.createTempFile("notes", ".json").apply { delete() })
        val notes = NotesService(api, store, account).notesIn(NoteTiles.Bbox(-80.9, 35.1, -80.6, 35.4))
        assertEquals("/notes?bbox=-81%2C35%2C-80.5%2C35.5", server.takeRequest().target)
        assertEquals(listOf(1L), notes?.map { it.id })
    }

    @Test
    fun `searches presets with the geometry and asks for duplicates near the point`() = runBlocking {
        server.enqueue(MockResponse(body = """{"results":[],"brands":[]}"""))
        server.enqueue(MockResponse(body = """{"results":[]}"""))
        val service = QuickEditService(api, account, PlaceService(api, CoroutineScope(Dispatchers.IO)))
        service.searchPresets("caf", "point")
        service.duplicates(35.2, -80.8, "amenity/cafe")
        assertEquals("/osm/presets/search?q=caf&geometry=point", server.takeRequest().target)
        assertEquals("/osm/duplicates?lat=35.2&lng=-80.8&presetId=amenity%2Fcafe", server.takeRequest().target)
    }
}
