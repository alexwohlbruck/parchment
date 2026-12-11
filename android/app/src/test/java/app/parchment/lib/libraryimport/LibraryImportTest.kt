package app.parchment.lib.libraryimport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

// The web's google-maps-url, google-takeout and import-review tests.

class GoogleMapsUrlTest {
    @Test
    fun readsTheCidFromTheHexFeatureId() {
        val url = "https://www.google.com/maps/place/Katz's+Delicatessen/data=!4m2!3m1!1s0x89c2598b4a8b9f15:0x3a7a2c1ff0c3d9f4"
        assertEquals(GoogleMapsLink(cid = "3a7a2c1ff0c3d9f4".toULong(16).toString()), readGoogleMapsUrl(url))
    }

    @Test
    fun readsACidLinkAsIs() {
        assertEquals(GoogleMapsLink(cid = "4214305287469451764"), readGoogleMapsUrl("http://maps.google.com/?cid=4214305287469451764"))
    }

    @Test
    fun readsADroppedPinAsCoordinates() {
        assertEquals(GoogleMapsLink(lat = 40.7223431, lng = -73.987353), readGoogleMapsUrl("https://www.google.com/maps/search/40.7223431,-73.987353"))
        assertEquals(GoogleMapsLink(lat = -33.8568, lng = 151.2153), readGoogleMapsUrl("https://maps.google.com/?q=-33.8568,151.2153"))
    }

    @Test
    fun givesNothingForALinkItCannotPlace() {
        assertEquals(GoogleMapsLink(), readGoogleMapsUrl("https://www.google.com/maps/search/pizza"))
        assertEquals(GoogleMapsLink(), readGoogleMapsUrl("not a url"))
        assertEquals(GoogleMapsLink(), readGoogleMapsUrl("http://maps.google.com/?q=0,0"))
    }
}

class GoogleTakeoutTest {
    private val listCsv = listOf(
        "Title,Note,URL,Tags,Comment",
        ",,,,",
        "\"Katz's Delicatessen\",\"Pastrami, obviously\",https://www.google.com/maps/place/Katz's+Delicatessen/data=!4m2!3m1!1s0x89c2598b4a8b9f15:0x10,,",
        "\"40.7128,-74.006\",,\"https://www.google.com/maps/search/40.7128,-74.006\",,",
    ).joinToString("\n")

    private val starred = """
        {"type":"FeatureCollection","features":[
          {"type":"Feature","geometry":{"type":"Point","coordinates":[-73.987353,40.7223431]},
           "properties":{"google_maps_url":"http://maps.google.com/?cid=42","location":{"name":"Russ & Daughters","address":"179 E Houston St"}}},
          {"type":"Feature","geometry":{"type":"Point","coordinates":[0,0]},
           "properties":{"google_maps_url":"http://maps.google.com/?cid=43","location":{"name":"No position"}}},
          {"type":"Feature","geometry":{"type":"Point","coordinates":[0,0]},
           "properties":{"google_maps_url":"http://maps.google.com/?q=0,0","location":{"name":"Pin at 0,0"}}}
        ]}
    """.trimIndent()

    private val labeled = """
        {"type":"FeatureCollection","features":[
          {"type":"Feature","geometry":{"coordinates":[-80.84,35.22]},"properties":{"name":"Home","address":"1 Main St"}},
          {"type":"Feature","geometry":{"coordinates":[-80.85,35.23]},"properties":{"name":"Climbing gym","address":"2 Rock Rd"}}
        ]}
    """.trimIndent()

    private val reviews = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":{"coordinates":[1,2]},"properties":{"google_maps_url":"x","five_star_rating_published":5}}]}"""

    @Test
    fun turnsEachSavedListCsvIntoAListNamedAfterTheFile() {
        val lists = readGoogleTakeout(listOf(TakeoutFile("Takeout/Saved/Want to go.csv", listCsv))).lists
        assertEquals(1, lists.size)
        assertEquals("Want to go", lists[0].name)
        val (katz, pin) = lists[0].entries
        assertEquals(listOf("Katz's Delicatessen", "Pastrami, obviously", "16"), listOf(katz.name, katz.note, katz.googleCid))
        assertEquals(Triple(40.7128, -74.006, true), Triple(pin.lat, pin.lng, pin.pin))
    }

    @Test
    fun readsStarredPlacesWithTheirPositionLeavingOutZeroZero() {
        val list = readGoogleTakeout(listOf(TakeoutFile("Takeout/Maps (your places)/Saved Places.json", starred))).lists[0]
        assertEquals(ImportList.Kind.Starred, list.kind)
        val first = list.entries[0]
        assertEquals(listOf("Russ & Daughters", "42", "179 E Houston St"), listOf(first.name, first.googleCid, first.address))
        assertEquals(40.7223431 to -73.987353, first.lat to first.lng)
        assertEquals(false, first.pin)
        assertEquals("43", list.entries[1].googleCid)
        assertNull(list.entries[1].lat)
        assertEquals(ImportEntry(list.entries[2].key, "Pin at 0,0"), list.entries[2])
    }

    @Test
    fun readsLabeledPlacesAsHomeWorkOrACustomLabel() {
        val source = readGoogleTakeout(listOf(TakeoutFile("Takeout/Maps/My labeled places/Labeled places.json", labeled)))
        assertTrue(source.lists.isEmpty())
        assertEquals(listOf("Home" to LabeledEntry.Label.Home, "Climbing gym" to LabeledEntry.Label.Custom), source.labeled.map { it.name to it.label })
    }

    @Test
    fun skipsReviewsAndFilesItDoesNotKnow() {
        val source = readGoogleTakeout(
            listOf(
                TakeoutFile("Takeout/Maps (your places)/Reviews.json", reviews),
                TakeoutFile("Takeout/archive_browser.json", """{"not":"geo"}"""),
                TakeoutFile("Takeout/Other.csv", "a,b\n1,2"),
            ),
        )
        assertEquals(ImportSource(), source)
    }

    @Test
    fun opensATakeoutZip() {
        val zip = javaClass.getResourceAsStream("/library-import/takeout.zip")!!.readBytes()
        val files = readTakeoutFiles(listOf("takeout.zip" to zip))
        assertEquals(
            listOf("Takeout/Saved/Want to go.csv", "Takeout/Maps (your places)/Saved Places.json", "Takeout/Maps/My labeled places/Labeled places.json", "Takeout/Maps (your places)/Reviews.json", "Takeout/archive_browser.json"),
            files.map { it.path },
        )
        val source = readGoogleTakeout(files)
        assertEquals(listOf(ImportList.Kind.List, ImportList.Kind.Starred), source.lists.map { it.kind })
        assertEquals(listOf("Katz's Delicatessen", "40.7128,-74.006", "Veselka"), source.lists[0].entries.map { it.name })
        assertEquals(2, source.labeled.size)
    }

    @Test
    fun refusesAFileThatIsNotAZip() {
        assertThrows(UnreadableArchiveException::class.java) { readTakeoutFiles(listOf("takeout.zip" to "nope".toByteArray())) }
        assertTrue(readTakeoutFiles(listOf("notes.txt" to "x".toByteArray())).isEmpty())
    }
}

class ImportReviewTest {
    private val list = ImportList(
        "l", "Trip", ImportList.Kind.List,
        listOf(ImportEntry("a", "A", googleCid = "1"), ImportEntry("b", "B", 10.0, 20.0), ImportEntry("c", "C", 12.0, 22.0), ImportEntry("d", "D")),
    )

    private fun resolved(key: String, status: ImportStatus, lat: Double = 0.0, lng: Double = 0.0) =
        ResolvedCandidate(key, status, if (status == ImportStatus.Missing) null else ImportedPlace(mapOf("osm" to key), key, lat = lat, lng = lng))

    @Test
    fun countsFoundGuessedAndMissingTreatingUnresolvedAsMissing() {
        val byKey = mapOf("a" to resolved("a", ImportStatus.Guessed), "b" to resolved("b", ImportStatus.Matched), "c" to resolved("c", ImportStatus.Located))
        assertEquals(ListCounts(4, 2, 1, 1), countList(list, byKey))
    }

    @Test
    fun averagesPlacedEntriesAndIgnoresGuesses() {
        val byKey = mapOf("a" to resolved("a", ImportStatus.Guessed, 50.0, 50.0), "b" to resolved("b", ImportStatus.Matched, 10.0, 20.0), "c" to resolved("c", ImportStatus.Located, 12.0, 22.0))
        assertEquals(LatLng(11.0, 21.0), placedCenter(list.entries, byKey))
        assertNull(placedCenter(list.entries, emptyMap()))
    }

    @Test
    fun ordersEntriesAndListsWithCoordinatesFirst() {
        assertEquals(listOf("b", "c", "a", "d"), resolveOrder(list).map { it.key })
        val bare = ImportList("bare", "Bare", ImportList.Kind.List, listOf(ImportEntry("x", "X")))
        assertEquals(listOf("l", "bare"), listOrder(listOf(bare, list)).map { it.key })
    }

    @Test
    fun givesEachCityItsOwnAnchorBiggestFirstIgnoringGuesses() {
        val entries = listOf("n1", "n2", "c1", "g").map { ImportEntry(it, it) }
        val byKey = mapOf(
            "n1" to resolved("n1", ImportStatus.Matched, 40.72, -73.99), "n2" to resolved("n2", ImportStatus.Located, 40.78, -73.96),
            "c1" to resolved("c1", ImportStatus.Matched, 41.88, -87.63), "g" to resolved("g", ImportStatus.Guessed, 34.05, -118.24),
        )
        val anchors = searchAnchors(entries, byKey, LatLng(40.73, -73.99))
        assertEquals(2, anchors.size)
        assertEquals(40.75, anchors[0].lat, 0.01)
        assertEquals(LatLng(41.88, -87.63), anchors[1])
        assertEquals(LatLng(51.5, -0.12), searchAnchors(entries, byKey, LatLng(51.5, -0.12)).last())
    }
}
