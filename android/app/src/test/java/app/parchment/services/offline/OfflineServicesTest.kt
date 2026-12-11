package app.parchment.services.offline

import app.parchment.lib.layers.LayerLibrary
import app.parchment.lib.mapstyle.MapProjection
import app.parchment.lib.mapstyle.MapStyleVariant
import app.parchment.lib.offline.LayerOptions
import app.parchment.lib.offline.formatBytes
import app.parchment.services.map.BasemapStyleService
import app.parchment.services.map.StyleCache
import app.parchment.services.map.WebFiles
import app.parchment.services.map.toWebFile
import app.parchment.services.storage.DeviceDatabase
import app.parchment.types.OfflineBounds
import app.parchment.types.OfflinePart
import app.parchment.types.OfflineRegion
import app.parchment.types.OfflineRegionStatus
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class OfflineServicesTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val root = Files.createTempDirectory("offline").toFile()
    private val files = OfflineFiles(root) { 1_000_000_000L }

    @Test fun `formats bytes in decimal steps`() {
        val us = Locale.US
        assertEquals("950 byte", formatBytes(950.0, us))
        assertEquals("2 kB", formatBytes(1_500.0, us))
        assertEquals("4.6 MB", formatBytes(4_560_000.0, us))
        assertEquals("48 MB", formatBytes(48_300_000.0, us))
        assertEquals("1.3 GB", formatBytes(1_250_000_000.0, us))
    }

    @Test fun `keeps fields this build does not know, and drops cleared ones`() = runBlocking {
        val database = DeviceDatabase.open(context, context.getDatabasePath("device-offline.db"))
        val repository = OfflineRegionRepository { database.offlineRegions() }
        val region = OfflineRegion(
            id = "a", server = "https://api.test", name = "Uptown", bounds = OfflineBounds(-74.0, 40.74, -73.96, 40.77), layers = emptyList(),
            parts = listOf(OfflinePart.Tiles), keepUntil = "2027-01-01", status = OfflineRegionStatus.Downloading, total = 10, saved = 0, failed = 0,
            bytes = 0, createdAt = "2026-12-01T00:00:00Z", updatedAt = "2026-12-01T00:00:00Z",
        )
        repository.save(region)
        val stored = database.offlineRegions().get("a")!!
        database.offlineRegions().put(stored.copy(row = stored.row.dropLast(1) + ""","future":"kept"}"""))
        repository.save(region.copy(name = "Downtown", keepUntil = null))
        val row = Json.parseToJsonElement(database.offlineRegions().get("a")!!.row).jsonObject
        assertEquals("kept", row["future"]?.jsonPrimitive?.content)
        assertEquals("Downtown", row["name"]?.jsonPrimitive?.content)
        assertNull(row["keepUntil"])
        assertEquals("[-74.0,40.74,-73.96,40.77]", row["bounds"].toString())
        assertEquals("Downtown", repository.all().single().name)
        database.close()
    }

    @Test fun `answers region styles from their files and leaves other hosts alone`() {
        files.writeText(files.style("abc", OfflinePart.Tiles), """{"version":8}""")
        val client = OkHttpClient.Builder().addInterceptor(OfflineStyleInterceptor(files)).build()
        client.newCall(Request.Builder().url("https://offline.parchment.invalid/abc/tiles.json").build()).execute().use {
            assertEquals(200, it.code)
            assertEquals("""{"version":8}""", it.body.string())
        }
        client.newCall(Request.Builder().url("https://offline.parchment.invalid/abc/terrain.json").build()).execute().use { assertEquals(404, it.code) }
    }

    @Test fun `serves only saved glyph ranges`() {
        val glyphs = OfflineGlyphs(files, OkHttpClient(), kotlinx.coroutines.GlobalScope)
        files.write(File(File(files.glyphs, "Test Font"), "1024-1279.pbf")) { it.writeBytes(byteArrayOf(1)) }
        assertNotNull(glyphs.find("fonts/Test Font/1024-1279.pbf"))
        assertNull(glyphs.find("fonts/Test Font/0-255.pbf"))
        assertNull(glyphs.find("styles/v1/manifest.json"))
    }

    @Test fun `writes atomically and leaves no temporary files`() {
        val target = files.pkg("abc", app.parchment.types.OfflinePackageKind.Places)
        files.writeText(target, "{}")
        files.writeText(target, "[]")
        assertEquals("[]", target.readText())
        assertEquals(listOf("places.json"), target.parentFile!!.list()!!.toList())
        assertTrue(files.removeArea("abc"))
        assertFalse(target.exists())
    }

    /** The map finds a saved tile only when it asks for the byte-identical URL. */
    @Test fun `every saved template is one the map asks for`() = runBlocking {
        val export = File("../../web/public")
        assumeTrue(File(export, "styles/v1/manifest.json").exists())
        val web = WebFiles { path -> File(export, path).takeIf { it.isFile }?.toWebFile() }
        val styles = BasemapStyleService(web, StyleCache(Files.createTempDirectory("styles").toFile()), OkHttpClient()) { "https://map.parchment.app" }
        val server = "https://api.parchment.app"
        val variant = MapStyleVariant("charlotte", dark = false, poiStyle = "badge", hdRoads = true)
        val sources = OfflineMapSources(styles) { File(export, "fonts").list().orEmpty().toSet() }
        val options = LayerOptions.build(sources.inputs(server, variant, LayerLibrary())!!)
        val flat = styles.load(variant, server, MapProjection.Mercator)
        val runtime = flat.json + styles.load(variant, server, MapProjection.Mercator, decks = true).json
        val added = flat.controls.terrain3d.source.tiles + listOfNotNull(flat.controls.tunnels?.tiles)
        val templates = options.flatMap { it.sources }.flatMap { it.tiles }
        assertTrue(templates.size > 3)
        for (template in templates) assertTrue(template, JsonPrimitive(template).toString() in runtime || template in added)
        assertTrue(sources.fontstacks().isNotEmpty())
    }
}
