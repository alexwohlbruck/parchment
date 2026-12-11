package app.parchment.lib.dataexport

import app.parchment.lib.geofile.GeoGeometry
import app.parchment.lib.geofile.parseGeoData
import app.parchment.lib.geofile.toGpx
import app.parchment.lib.geofile.toKml
import app.parchment.lib.layers.ConfiguredIntegration
import app.parchment.lib.layers.IntegrationCapability
import app.parchment.types.Bookmark
import app.parchment.types.Collection
import app.parchment.types.DecryptedPoint
import app.parchment.types.SavedCanvas
import app.parchment.types.SavedRoute
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.util.zip.ZipInputStream

/** The web's export fixture (`export-fixtures.ts`), written out as `data-export/export.json`. */
private object Fixture {
    val root = Json.parseToJsonElement(javaClass.getResourceAsStream("/data-export/export.json")!!.bufferedReader().readText()).jsonObject
    val meta = root["meta"]!!.jsonObject.let { ExportMeta(it["exportedAt"]!!.jsonPrimitive.content, it["appVersion"]!!.jsonPrimitive.content) }
    val data: Map<ExportModule, JsonElement> = ExportModule.entries.associateWith { root["data"]!!.jsonObject[it.id]!! }

    fun unzip(bytes: ByteArray): Map<String, String> = ZipInputStream(bytes.inputStream()).use { zip ->
        generateSequence { zip.nextEntry }.associate { it.name to zip.readBytes().decodeToString() }
    }

    fun json(text: String) = Json.parseToJsonElement(text)
}

private fun json(text: String) = Json.parseToJsonElement(text)

class ExportFormatTest {
    @Test
    fun readsEachModuleBackExactlyAsWritten() {
        for (module in ExportModule.entries) {
            val document = exportDocument(module, Fixture.data.getValue(module), Fixture.meta)
            val (read, back) = readExportDocument(serializeDocument(document))
            assertEquals(module, read)
            assertEquals(document, back)
        }
    }

    @Test
    fun namesItsFormatVersionAndModule() {
        val text = serializeDocument(exportDocument(ExportModule.Routes, Fixture.data.getValue(ExportModule.Routes), Fixture.meta))
        assertTrue(text.startsWith("{\n  \"format\": \"parchment-export\",\n  \"version\": 1,\n  \"module\": \"routes\""))
        assertTrue(text.endsWith("}\n"))
        assertEquals(Fixture.meta.exportedAt, json(text).jsonObject["exportedAt"]!!.jsonPrimitive.content)
    }

    @Test
    fun refusesWhatItCannotRead() {
        listOf(
            "not json",
            """{"type":"FeatureCollection","features":[]}""",
            """{"format":"parchment-export","version":2,"module":"routes","data":{}}""",
            """{"format":"parchment-export","version":1,"module":"photos","data":{}}""",
            """{"format":"parchment-export","version":1,"module":"routes"}""",
        ).forEach { text -> assertThrows(ExportFormatException::class.java) { readExportDocument(text) } }
    }

    @Test
    fun writesNumbersAsJavaScriptDoes() {
        assertEquals("""{"a":1,"b":40.75,"c":[],"d":null}""", compactJson(json("""{"a":1.0,"b":40.75,"c":[],"d":null}""")))
        assertEquals("osm-edits", ExportModule.OsmEdits.slug)
    }
}

class ExportArchiveTest {
    @Test
    fun writesOneJsonFilePerModulePlusOpenFormats() {
        assertEquals(
            listOf(
                "library.json", "library-places.geojson", "library-places.kml", "routes.json", "routes.gpx", "vehicles.json",
                "preferences.json", "history.json", "friends.json", "integrations.json", "osm-edits.json", "account.json",
            ),
            exportFiles(Fixture.data, Fixture.meta).map { it.path },
        )
    }

    @Test
    fun writesNoOpenFormatForALibraryWithNoPlaces() {
        val library = JsonObject(Fixture.data.getValue(ExportModule.Library).jsonObject + mapOf("bookmarks" to JsonArray(emptyList()), "collections" to JsonArray(emptyList())))
        assertEquals(listOf("library.json"), exportFiles(mapOf(ExportModule.Library to library), Fixture.meta).map { it.path })
    }

    @Test
    fun zipsEveryModuleWithAManifest() {
        val pkg = packageExport(Fixture.data, Fixture.meta, zone = ZoneOffset.UTC)
        val files = Fixture.unzip(pkg.bytes)
        val manifest = json(files.getValue(MANIFEST_PATH)).jsonObject
        assertEquals("parchment-export-2026-11-27.zip", pkg.filename)
        assertEquals("application/zip", pkg.mimeType)
        assertEquals(9, manifest["modules"]!!.jsonArray.size)
        assertEquals(files.keys.filter { it != MANIFEST_PATH }.sorted(), manifest["files"]!!.jsonArray.map { it.jsonObject["path"]!!.jsonPrimitive.content }.sorted())
    }

    @Test
    fun roundTripsEachModuleThroughTheArchive() {
        val files = Fixture.unzip(packageExport(Fixture.data, Fixture.meta).bytes)
        assertEquals(Fixture.data[ExportModule.Library], readExportDocument(files.getValue("library.json")).second["data"])
        assertEquals(Fixture.data[ExportModule.OsmEdits], readExportDocument(files.getValue("osm-edits.json")).second["data"])
    }

    @Test
    fun handsOverASingleModuleAsItsOwnFile() {
        val pkg = packageExport(mapOf(ExportModule.Vehicles to Fixture.data.getValue(ExportModule.Vehicles)), Fixture.meta, zone = ZoneOffset.UTC)
        assertEquals("parchment-vehicles-2026-11-27.json", pkg.filename)
        assertEquals("application/json", pkg.mimeType)
    }

    @Test
    fun zipsASingleModuleThatComesWithOpenFormats() {
        val pkg = packageExport(mapOf(ExportModule.Routes to Fixture.data.getValue(ExportModule.Routes)), Fixture.meta, zone = ZoneOffset.UTC)
        assertEquals("parchment-routes-2026-11-27.zip", pkg.filename)
        assertEquals(listOf(MANIFEST_PATH, "routes.gpx", "routes.json"), Fixture.unzip(pkg.bytes).keys.sorted())
    }

    @Test
    fun listsWhatCouldNotBeDecryptedOrFetched() {
        val vehicles = mapOf(ExportModule.Vehicles to Fixture.data.getValue(ExportModule.Vehicles))
        val issue = ExportIssue(ExportIssue.Kind.Route, "r9", ExportIssue.Reason.Locked)
        val withIssue = json(Fixture.unzip(packageExport(vehicles, Fixture.meta, listOf(issue)).bytes).getValue(MANIFEST_PATH)).jsonObject
        assertEquals(json("""[{"kind":"route","id":"r9","reason":"locked"}]"""), withIssue["issues"])
        val pkg = packageExport(vehicles, Fixture.meta, failedModules = listOf(ExportModule.Routes), zone = ZoneOffset.UTC)
        assertEquals("parchment-vehicles-2026-11-27.zip", pkg.filename)
        assertEquals(json("""["routes"]"""), json(Fixture.unzip(pkg.bytes).getValue(MANIFEST_PATH)).jsonObject["failedModules"])
    }

    /** An export the web made reads here document for document, so either client's archive is interchangeable. */
    @Test
    fun readsTheWebsArchive() {
        val files = Fixture.unzip(javaClass.getResourceAsStream("/data-export/parchment-export-2026-11-27-web.zip")!!.readBytes())
        val native = exportFiles(Fixture.data, Fixture.meta)
        assertEquals((listOf(MANIFEST_PATH) + native.map { it.path }).sorted(), files.keys.sorted())
        ExportModule.entries.forEach { assertEquals(Fixture.data[it], readExportDocument(files.getValue("${it.slug}.json")).second["data"]) }
        val issue = ExportIssue(ExportIssue.Kind.Route, "r9", ExportIssue.Reason.Locked)
        assertEquals(json(files.getValue(MANIFEST_PATH)), exportManifest(Fixture.data, native, Fixture.meta, listOf(issue)))
        assertEquals(json(files.getValue("library-places.geojson")), json(native[1].content))
        assertEquals(files.getValue("library.json"), native[0].content)
    }
}

class ExportPlacesTest {
    private val places = libraryPlaces(Fixture.data.getValue(ExportModule.Library).jsonObject)
    private val tracks = routeTracks(Fixture.data.getValue(ExportModule.Routes).jsonObject["routes"]!!.jsonArray)

    @Test
    fun includesBookmarksAndPrivateCollectionsNamedAfterTheirCollections() {
        val features = places["features"]!!.jsonArray.map { it.jsonObject }
        assertEquals(
            listOf(
                json("""{"name":"Café & Bar","address":"2 Elm St","collections":"Coffee","osm":"node/1"}"""),
                json("""{"name":"Clinic <East>","address":"1 Main St","collections":"Doctors","osm":"node/7"}"""),
            ),
            features.map { it["properties"] },
        )
        assertEquals(json("[-73.98,40.75]"), features[0]["geometry"]!!.jsonObject["coordinates"])
    }

    @Test
    fun readsBackFromGeoJsonAndKmlWithTheSamePlaces() {
        val geojson = parseGeoData(compactJson(places), "places.geojson").collection
        val kml = parseGeoData(toKml(places, "Saved places"), "places.kml").collection
        for (parsed in listOf(geojson, kml)) {
            val features = parsed["features"]!!.jsonArray.map { it.jsonObject }
            assertEquals(places["features"]!!.jsonArray.map { it.jsonObject["properties"] }, features.map { it["properties"] })
        }
    }

    @Test
    fun carriesElevationAndSkipsRoutesWithNoPath() {
        assertEquals(listOf(listOf(-80.0, 35.0, 200.0), listOf(-80.05, 35.05, 210.0), listOf(-80.1, 35.1, 205.0)), (tracks[0].geometry as GeoGeometry.LineString).coordinates)
        val route = Fixture.data.getValue(ExportModule.Routes).jsonObject["routes"]!!.jsonArray[0].jsonObject
        val short = JsonObject(route + ("body" to JsonObject(route["body"]!!.jsonObject + ("geometry" to json("[[-80,35]]")))))
        assertTrue(routeTracks(listOf(short)).isEmpty())
    }

    @Test
    fun writesAGpxTrackWithItsNameAndElevation() {
        val gpx = toGpx(tracks, "Saved routes")
        assertTrue(gpx.contains("<trk><name>Greenway loop</name>"))
        assertTrue(gpx.contains("<ele>210</ele>"))
        val track = parseGeoData(gpx, "routes.gpx").collection["features"]!!.jsonArray[0].jsonObject
        assertEquals("Greenway loop", track["properties"]!!.jsonObject["name"]!!.jsonPrimitive.content)
    }
}

class ExportDocumentsTest {
    private val collection = Collection(
        id = "c1", userId = "u1", isPublic = true, scheme = "server-key", resharingPolicy = "owner-only", publicToken = "share-token",
        publicRole = "viewer", metadataEncrypted = "ciphertext", metadataKeyVersion = 2, name = "Coffee", icon = "Coffee", role = "owner",
        createdAt = "2026-01-01T00:00:00Z", updatedAt = "2026-01-02T00:00:00Z",
    )

    @Test
    fun keepsWhatTheUserMadeAndDropsShareTokensAndCiphertext() {
        assertEquals(
            json("""{"id":"c1","scheme":"server-key","isPublic":true,"resharingPolicy":"owner-only","name":"Coffee","description":null,"icon":"Coffee","iconPack":null,"iconColor":null,"createdAt":"2026-01-01T00:00:00Z","updatedAt":"2026-01-02T00:00:00Z","archivedAt":null}"""),
            exportCollection(collection),
        )
    }

    @Test
    fun carriesAPrivateCollectionsDecryptedPlaces() {
        val point = DecryptedPoint("p1", "c1", emptyMap(), "Clinic", null, 1.0, 2.0, "Cross", "lucide", "red", createdAt = "2026-01-01T00:00:00Z")
        val private = collection.copy(scheme = "user-e2ee")
        assertEquals("Clinic", exportCollection(private, listOf(point))["points"]!!.jsonArray[0].jsonObject["name"]!!.jsonPrimitive.content)
        assertEquals(JsonArray(emptyList()), exportCollection(private)["points"])
    }

    @Test
    fun dropsTheOwnerAndTreatsUnknownMembershipAsNone() {
        val bookmark = Bookmark("b1", mapOf("osm" to "node/1"), "Café", lat = 1.0, lng = 2.0, icon = "Coffee", iconColor = "amber", userId = "u1")
        assertNull(exportBookmark(bookmark)["userId"])
        assertEquals(JsonArray(emptyList()), exportBookmark(bookmark)["collectionIds"])
        assertEquals(json("""["c2","c1"]"""), exportBookmark(bookmark.copy(collectionIds = listOf("c2", "c1")))["collectionIds"])
        assertEquals(json("""["c1"]"""), exportBookmark(bookmark.copy(collectionIds = listOf("c2", "c1")), setOf("c1"))["collectionIds"])
    }

    @Test
    fun exportsTheDecryptedBodyNotTheEnvelope() {
        val canvas = SavedCanvas("cv1", userId = "u1", scheme = "user-e2ee", bodyEncrypted = "ciphertext", name = "Ideas", body = JsonObject(mapOf("layers" to JsonArray(emptyList()))))
        assertNull(exportCanvas(canvas)["bodyEncrypted"])
        assertEquals(json("""{"layers":[]}"""), exportCanvas(canvas)["body"])
        assertFalse(isCanvasLocked(canvas))
        assertTrue(isCanvasLocked(canvas.copy(body = null)))
        assertTrue(isCanvasLocked(canvas.copy(scheme = "server-key", undecryptable = true)))
        val route = SavedRoute("r1", userId = "u1", scheme = "user-e2ee", bodyEncrypted = "ciphertext")
        assertNull(exportRoute(route, JsonObject(emptyMap()))["bodyEncrypted"])
    }

    @Test
    fun flagsANameWhoseEnvelopeWouldNotOpen() {
        assertTrue(isNameLocked("ciphertext", null))
        assertFalse(isNameLocked("ciphertext", "Walk"))
        assertFalse(isNameLocked(null, null))
    }

    @Test
    fun leavesEveryCredentialOutOfTheConfig() {
        assertEquals(
            json("""{"host":"https://tracker.example.com","nested":{"units":"km"},"list":[{"label":"kept"}]}"""),
            withoutCredentials(json("""{"host":"https://tracker.example.com","apiKey":"k","api_key":"k","accessToken":"t","clientSecret":"s","password":"p","nested":{"refreshToken":"r","units":"km"},"list":[{"privateKey":"x","label":"kept"}]}""")),
        )
    }

    @Test
    fun keepsWhichCapabilitiesAreOn() {
        val record = ConfiguredIntegration(
            "dawarich", json("""{"host":"https://d.example.com","apiKey":"secret"}""").jsonObject, "user-e2ee",
            listOf(IntegrationCapability("locationHistory", true)), id = "i1",
        )
        assertEquals(
            json("""{"id":"i1","integrationId":"dawarich","scheme":"user-e2ee","config":{"host":"https://d.example.com"},"capabilities":[{"id":"locationHistory","active":true}]}"""),
            exportIntegration(record),
        )
    }

    @Test
    fun countsARecordAsPrivateWhenEncryptedOrSealed() {
        assertTrue(isPrivateRecord("user-e2ee", null))
        assertTrue(isPrivateRecord("server-key", "ciphertext"))
        assertFalse(isPrivateRecord("server-key", null))
    }
}
