package app.parchment.wear.services.offline

import app.parchment.lib.map.RasterManifest
import app.parchment.lib.map.TileId
import app.parchment.wear.lib.offline.AreaPhase
import app.parchment.wear.lib.offline.AreaSource
import app.parchment.wear.lib.offline.OfflineArea
import app.parchment.wear.services.map.OfflineTiles
import app.parchment.wear.stores.OfflineStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Against a server answering as 31l's endpoints do, with the shared PMTiles fixture as the pack. */
class OfflineDownloadsTest {
    private val pack = File("../core/src/test/resources/pmtiles/pack.pmtiles").readBytes()
    private val packId = "a".repeat(32)
    private val server = MockWebServer()
    private val requests = mutableListOf<RecordedRequest>()
    private var statusCalls = 0
    private var createStatus = 202
    private lateinit var root: File
    private lateinit var store: OfflineStore
    private lateinit var tiles: OfflineTiles
    private lateinit var downloads: OfflineDownloads

    private val manifest = RasterManifest("v1", listOf("watch-dark"), template = "/tiles/raster/{version}/{variant}/{scale}/{z}/{x}/{y}.webp")

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                requests += request
                val path = request.url.encodedPath
                return when {
                    path == "/tiles/raster/packs" && createStatus != 202 -> MockResponse.Builder().code(createStatus).body("{}").build()
                    path == "/tiles/raster/packs" -> MockResponse.Builder().code(202).body("""{"packId":"$packId","tileCount":5045,"estimatedBytes":121080000}""").build()
                    path == "/tiles/raster/packs/$packId" -> {
                        statusCalls++
                        val ready = statusCalls > 1
                        MockResponse.Builder().body("""{"status":"${if (ready) "ready" else "rendering"}","progress":${if (ready) 1 else 0.5},"bytes":${if (ready) pack.size else null},"version":"v1"}""").build()
                    }
                    path == "/tiles/raster/packs/$packId/file" -> {
                        val from = request.headers["Range"]?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
                        if (from == null) {
                            MockResponse.Builder().body(Buffer().write(pack)).addHeader("ETag", "\"e\"").build()
                        } else {
                            MockResponse.Builder().code(206).body(Buffer().write(pack.copyOfRange(from, pack.size)))
                                .addHeader("Content-Range", "bytes $from-${pack.size - 1}/${pack.size}").addHeader("ETag", "\"e\"").build()
                        }
                    }
                    else -> MockResponse.Builder().code(404).build()
                }
            }
        }
        server.start()
        root = Files.createTempDirectory("offline").toFile()
        store = OfflineStore(null)
        tiles = OfflineTiles(root)
        val url = server.url("/").toString().trimEnd('/')
        downloads = OfflineDownloads(store, tiles, PackClient({ url }, { "token" }), { manifest }, clock = { 1_000L }, pollMs = 0)
    }

    @After
    fun tearDown() {
        server.close()
        root.deleteRecursively()
    }

    private fun save(id: String = "uptown") = store.update {
        it + OfflineArea(id, "Uptown", -80.86, 34.9, -80.8, 35.0, AreaSource.Watch, "watch-dark", 2, usedAtMs = 1)
    }

    @Test
    fun makesWaitsAndDownloadsAPackThenReadsTilesFromIt() = runTest {
        save()
        assertEquals(DownloadRun.Done, downloads.run())
        val area = store.area("uptown")!!
        assertEquals(AreaPhase.Ready, area.phase)
        assertEquals(packId, area.packId)
        assertEquals(pack.size.toLong(), area.bytes)
        assertEquals("v1", area.version)
        assertEquals(1_000L, area.downloadedAtMs)
        val created = requests.first()
        assertEquals("POST", created.method)
        assertEquals("Bearer token", created.headers["Authorization"])
        assertTrue(created.body!!.utf8().contains("\"variant\":\"watch-dark\""))
        assertEquals(2, statusCalls)
        tiles.use(store.areas.value)
        assertArrayEquals("14/4513/6490".toByteArray(), tiles.tile("watch-dark", 2, TileId(14, 4513, 6490)))
    }

    @Test
    fun resumesAnInterruptedDownloadWithRange() = runTest {
        save()
        store.edit("uptown") { it.copy(packId = packId, phase = AreaPhase.Downloading) }
        tiles.partFile(packId).writeBytes(pack.copyOfRange(0, 1_000))
        File(tiles.partFile(packId).path + ".etag").writeText("\"e\"")
        assertEquals(DownloadRun.Done, downloads.run())
        val download = requests.last()
        assertEquals("bytes=1000-", download.headers["Range"])
        assertEquals("\"e\"", download.headers["If-Range"])
        assertArrayEquals(pack, tiles.packFile(packId).readBytes())
        assertEquals(AreaPhase.Ready, store.area("uptown")!!.phase)
    }

    @Test
    fun anAreaTooBigToSaveFails() = runTest {
        createStatus = 413
        save()
        assertEquals(DownloadRun.Done, downloads.run())
        assertEquals(AreaPhase.Failed, store.area("uptown")!!.phase)
    }

    @Test
    fun aBusyServerIsTriedAgainLater() = runTest {
        createStatus = 503
        save()
        assertEquals(DownloadRun.Later, downloads.run())
        assertEquals(AreaPhase.Pending, store.area("uptown")!!.phase)
    }

    @Test
    fun aPackFromAnOlderMapIsRefreshedAfterSixtyDays() = runTest {
        save()
        store.edit("uptown") { it.copy(phase = AreaPhase.Ready, packId = "b".repeat(32), version = "v0", downloadedAtMs = 0) }
        tiles.packFile("b".repeat(32)).writeBytes(pack)
        val later = OfflineDownloads(store, tiles, PackClient({ server.url("/").toString().trimEnd('/') }, { null }), { manifest }, clock = { 61L * 24 * 60 * 60 * 1000 }, pollMs = 0)
        assertEquals(DownloadRun.Done, later.run())
        val area = store.area("uptown")!!
        assertEquals(packId, area.packId)
        assertEquals("v1", area.version)
        assertTrue(!tiles.packFile("b".repeat(32)).exists())
    }
}
