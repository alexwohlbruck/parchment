package app.parchment.services.map

import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Headers.Companion.headersOf
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private val VARIANT = MapStyleVariant("charlotte", dark = false, poiStyle = "badge", hdRoads = true)
private const val GROUPS = """{"labels":{"poi":["POI"]},"basemap":{},"indoor":[]}"""
private const val CONTROLS = """{"terrain3d":{"sourceId":"dem","source":{"type":"raster-dem","tiles":["t"],"encoding":"terrarium","tileSize":512,"maxzoom":15,"attribution":"a"},"terrain":{"source":"dem","exaggeration":1}},"decks":{"detailSource":"detail","deckSourceLayer":"bridge_decks","tileParam":"decks=1"},"tunnels":{"tiles":"{{tiles}}/tunnel_cuts/{z}/{x}/{y}?v=1"}}"""

private fun manifest(style: String, sprite: String = "sprite-charlotte-light.1", dark: String = "charlotte-dark-badge-hd.1.json") = """
    {"schema":1,"styles":{"charlotte-light-badge-hd":"$style","charlotte-dark-badge-hd":"$dark"},"sprites":{"charlotte-light":"$sprite","charlotte-dark":"sprite-charlotte-dark.1"},
     "files":{"globe.pmtiles":"globe.1.pmtiles","layer-groups.json":"layer-groups.1.json","controls.json":"controls.1.json","overlays.json":"overlays.1.json"}}
""".trimIndent()

private fun spriteFiles(base: String) =
    listOf("$base.json", "$base.png", "$base@2x.json", "$base@2x.png").associate { "styles/v1/$it" to "{}" }

/** A bundle holding style `.1` and everything it needs. */
private fun bundle() = mapOf(
    "styles/v1/manifest.json" to manifest("charlotte-light-badge-hd.1.json"),
    "styles/v1/charlotte-light-badge-hd.1.json" to """{"version":8,"sprite":"{{assets}}/styles/v1/x","tiles":"{{tiles}}","sources":{"detail":{"tiles":["{{tiles}}/detail?v=1"]}},"n":1}""",
    "styles/v1/globe.1.pmtiles" to "pmtiles",
    "styles/v1/layer-groups.1.json" to GROUPS,
    "styles/v1/controls.1.json" to CONTROLS,
    "styles/v1/overlays.1.json" to "{}",
    "styles/v1/charlotte-dark-badge-hd.1.json" to """{"version":8,"n":1,"dark":true}""",
    "fonts/Geist Regular/0-255.pbf" to "glyphs",
) + spriteFiles("sprite-charlotte-light.1") + spriteFiles("sprite-charlotte-dark.1")

private class MapFiles(private val files: Map<String, String>) : WebFiles {
    override fun find(path: String) = files[path]?.toByteArray()?.let { bytes -> WebFile(bytes.size.toLong()) { bytes.inputStream() } }
}

class BasemapStyleServiceTest {
    private val origin = MockWebServer()
    private lateinit var dir: File
    private lateinit var cache: StyleCache
    private lateinit var service: BasemapStyleService

    @Before
    fun start() {
        origin.start()
        dir = Files.createTempDirectory("basemap").toFile()
        cache = StyleCache(dir)
        service = BasemapStyleService(MapFiles(bundle()), cache, OkHttpClient()) { origin.url("/").toString().trimEnd('/') }
    }

    @After
    fun stop() {
        origin.close()
        dir.deleteRecursively()
    }

    private fun load() = runBlocking { service.load(VARIANT, "https://api.example.com", MapProjection.Globe) }

    @Test
    fun `asks the detail tiles for the decks and fills in the tunnel tiles`() {
        val style = runBlocking { service.load(VARIANT, "https://api.example.com", MapProjection.Globe, decks = true) }
        assertTrue(style.deckPieces)
        assertTrue(style.json.contains(""""https://api.example.com/proxy/barrelman/detail?v=1&decks=1""""))
        assertEquals("https://api.example.com/proxy/barrelman/tunnel_cuts/{z}/{x}/{y}?v=1", style.controls.tunnels?.tiles)
        assertTrue(!load().json.contains("decks=1"))
    }

    @Test
    fun `loads the bundled style with its origins and projection filled in`() {
        val style = load()
        val base = origin.url("/").toString().trimEnd('/')
        assertTrue(style.json.contains(""""sprite":"$base/styles/v1/x""""))
        assertTrue(style.json.contains(""""tiles":"https://api.example.com/proxy/barrelman""""))
        assertTrue(style.json.contains(""""projection":{"type":"globe"}"""))
        assertEquals(listOf("POI"), style.layerGroups.labels["poi"])
        assertEquals("dem", style.controls.terrain3d.sourceId)
    }

    @Test
    fun `downloads only the files the device lacks and uses them on the next load`() = runBlocking {
        origin.enqueue(MockResponse(headers = headersOf("ETag", "\"v2\""), body = manifest("charlotte-light-badge-hd.2.json")))
        origin.enqueue(MockResponse(headers = headersOf("Content-Type", "application/json"), body = """{"version":8,"n":2}"""))

        service.refresh(VARIANT, "https://api.example.com")

        assertEquals("/styles/v1/manifest.json", origin.takeRequest().target)
        assertEquals("/styles/v1/charlotte-light-badge-hd.2.json", origin.takeRequest().target)
        assertEquals(2, origin.requestCount)
        assertTrue(load().json.contains(""""n":2"""))
        assertEquals("\"v2\"", cache.etag())
    }

    @Test
    fun `refreshes the other flavor with the one in use, so a theme switch stays on one export`() = runBlocking {
        origin.enqueue(MockResponse(body = manifest("charlotte-light-badge-hd.2.json", dark = "charlotte-dark-badge-hd.2.json")))
        origin.enqueue(MockResponse(body = """{"version":8,"n":2}"""))
        origin.enqueue(MockResponse(body = """{"version":8,"n":2,"dark":true}"""))

        service.refresh(VARIANT, "https://api.example.com")

        val dark = service.load(VARIANT.copy(dark = true), "https://api.example.com", MapProjection.Globe)
        assertTrue(dark.json.contains(""""n":2"""))
        assertTrue(load().json.contains(""""n":2"""))
    }

    @Test
    fun `sends the ETag and fills in what an unchanged manifest still lacks`() = runBlocking {
        cache.commit(manifest("charlotte-light-badge-hd.2.json"), "\"v2\"")
        origin.enqueue(MockResponse(code = 304))
        origin.enqueue(MockResponse(body = """{"version":8,"n":2}"""))

        service.refresh(VARIANT, "https://api.example.com")

        assertEquals("\"v2\"", origin.takeRequest().headers["If-None-Match"])
        assertTrue(load().json.contains(""""n":2"""))
    }

    @Test
    fun `keeps the bundled style when the origin has no manifest`() = runBlocking {
        origin.enqueue(MockResponse(code = 404))
        service.refresh(VARIANT, "https://api.example.com")
        assertNull(cache.manifestText())
        assertTrue(load().json.contains(""""n":1"""))
    }

    @Test
    fun `keeps the old cache when a download fails partway`() = runBlocking {
        origin.enqueue(MockResponse(body = manifest("charlotte-light-badge-hd.2.json", sprite = "sprite-charlotte-light.2")))
        origin.enqueue(MockResponse(body = """{"version":8,"n":2}"""))
        origin.enqueue(MockResponse(headers = headersOf("Content-Type", "text/html"), body = "<!DOCTYPE html>"))

        service.refresh(VARIANT, "https://api.example.com")

        assertNull(cache.manifestText())
        assertTrue(load().json.contains(""""n":1"""))
    }

    @Test
    fun `answers the engine's requests for local web files, in ranges`() {
        val client = OkHttpClient.Builder()
            .addInterceptor(LocalWebFileInterceptor(setOf("https://map.example.com"), MapFiles(bundle())))
            .build()
        fun get(path: String, range: String? = null) = client.newCall(
            Request.Builder().url("https://map.example.com/$path").apply { range?.let { header("Range", it) } }.build(),
        ).execute()

        get("fonts/Geist%20Regular/0-255.pbf").use { assertEquals("glyphs", it.body.string()) }
        get("styles/v1/globe.1.pmtiles", "bytes=2-4").use {
            assertEquals(206, it.code)
            assertEquals("bytes 2-4/7", it.header("Content-Range"))
            assertEquals("til", it.body.string())
        }
    }
}

class StyleCacheTest {
    private lateinit var dir: File
    private lateinit var cache: StyleCache

    @Before
    fun start() {
        dir = Files.createTempDirectory("basemap").toFile()
        cache = StyleCache(dir)
    }

    @After
    fun stop() {
        dir.deleteRecursively()
    }

    @Test
    fun `swaps in a manifest and keeps only the files it or the previous one names`() {
        cache.put("charlotte-light-badge-hd.1.json") { it.write(byteArrayOf(1)) }
        cache.put("stale.json") { it.write(byteArrayOf(0)) }
        cache.commit(manifest("charlotte-light-badge-hd.1.json"), "\"v1\"")
        cache.put("charlotte-light-badge-hd.2.json") { it.write(byteArrayOf(2)) }
        cache.commit(manifest("charlotte-light-badge-hd.2.json"), "\"v2\"")

        assertEquals("charlotte-light-badge-hd.2.json", cache.manifest()!!.styleFile(VARIANT))
        assertEquals("\"v2\"", cache.etag())
        assertArrayEquals(byteArrayOf(1), cache.file("charlotte-light-badge-hd.1.json")!!.readBytes())
        assertNull(cache.file("stale.json"))
    }

    @Test
    fun `never exposes a file that failed to write`() {
        runCatching { cache.put("broken.json") { error("network dropped") } }
        assertNull(cache.file("broken.json"))
    }
}
