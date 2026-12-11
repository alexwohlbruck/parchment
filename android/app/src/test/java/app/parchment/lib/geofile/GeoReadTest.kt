package app.parchment.lib.geofile

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.fail
import org.junit.Test

class GeoReadTest {
    private fun features(result: GeoImportResult) = (result.collection["features"] as JsonArray).map { it.jsonObject }
    private fun props(feature: JsonObject) = feature["properties"]!!.jsonObject
    private fun type(feature: JsonObject) = (feature["geometry"]!!.jsonObject["type"] as JsonPrimitive).content

    private fun assertError(key: String, block: () -> Unit) {
        try {
            block()
            fail("expected $key")
        } catch (e: GeoImportError) {
            assertEquals(key, e.key)
        }
    }

    @Test
    fun readsTheExtensionCaseInsensitively() {
        assertEquals(GeoFormat.Gpx, formatFromFilename("tracks.GPX"))
        assertEquals(GeoFormat.GeoJson, formatFromFilename("places.geojson"))
        assertEquals(GeoFormat.Csv, formatFromFilename("data.tsv"))
        assertNull(formatFromFilename("archive.zip"))
    }

    @Test
    fun handlesQuotedFieldsDoubledQuotesAndEmbeddedNewlines() {
        assertEquals(listOf(listOf("name", "note"), listOf("A", "say \"hi\"\nthere")), parseDelimited("name,note\nA,\"say \"\"hi\"\"\nthere\""))
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2"), listOf("3", "4")), parseDelimited("a,b\r\n1,2\r\n\r\n3,4"))
    }

    @Test
    fun acceptsACollectionAFeatureOrABareGeometry() {
        val point = """{"type":"Point","coordinates":[1,2]}"""
        assertEquals(1, features(parseGeoData(point, "a.geojson")).size)
        assertEquals(1, features(parseGeoData("""{"type":"Feature","geometry":$point,"properties":{}}""", "a.geojson")).size)
    }

    @Test
    fun dropsFeaturesWithoutGeometryAndRejectsEmptyOrNonJson() {
        val text = """{"type":"FeatureCollection","features":[{"type":"Feature","geometry":null,"properties":{}},{"type":"Feature","geometry":{"type":"Point","coordinates":[0,0]},"properties":{}}]}"""
        assertEquals(1, features(parseGeoData(text, "a.geojson")).size)
        assertError("noFeatures") { parseGeoData("""{"type":"FeatureCollection","features":[]}""", "a.geojson") }
        assertError("notGeoJson") { parseGeoData("<html>", "a.geojson") }
    }

    @Test
    fun turnsCoordinateColumnsIntoPointsAndKeepsTheRest() {
        val result = parseGeoData("Name,Latitude,Longitude,Notes\nA,35.2,-80.8,first\nB,36,-81,", "a.csv")
        assertEquals(2, features(result).size)
        assertEquals("[-80.8,35.2]", features(result)[0]["geometry"]!!.jsonObject["coordinates"].toString())
        assertEquals(setOf("Name", "Notes"), props(features(result)[0]).keys)
        assertEquals(listOf("Name", "Notes"), result.properties)
    }

    @Test
    fun skipsUnusableRowsAndSaysWhatIsWrong() {
        assertEquals(2, features(parseGeoData("lat,lon\n1,2\nnorth,west\n100,2\n3,4", "a.csv")).size)
        assertError("csvNoCoordinates") { parseGeoData("name,notes\na,b", "a.csv") }
        assertError("csvNoRows") { parseGeoData("lat,lng\nnorth,west", "a.csv") }
        assertError("csvEmpty") { parseGeoData("lat,lng", "a.csv") }
    }

    @Test
    fun readsWktAndTabs() {
        val result = parseGeoData("name\twkt\nA\tLINESTRING (0 0, 1 1)", "a.tsv")
        assertEquals("LineString", type(features(result)[0]))
        assertEquals("Polygon", (fromWkt("POLYGON ((0 0, 1 0, 1 1, 0 0))")!!["type"] as JsonPrimitive).content)
        assertNull(fromWkt("CIRCLE (0 0)"))
    }

    @Test
    fun readsKmlPlacemarksAndGpxTracks() {
        val kml = """<?xml version="1.0"?>
            <kml xmlns="http://www.opengis.net/kml/2.2"><Document>
              <Placemark><name>Beehive</name><ExtendedData><Data name="kind"><value>hall</value></Data></ExtendedData>
                <Point><coordinates>174.7762,-41.2784,0</coordinates></Point>
              </Placemark>
            </Document></kml>"""
        val placemark = features(parseGeoData(kml, "a.kml")).single()
        assertEquals("Beehive", (props(placemark)["name"] as JsonPrimitive).content)
        assertEquals("hall", (props(placemark)["kind"] as JsonPrimitive).content)
        val gpx = """<?xml version="1.0"?>
            <gpx version="1.1" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>Ride</name><trkseg>
              <trkpt lat="-41.28" lon="174.77"></trkpt><trkpt lat="-41.29" lon="174.78"></trkpt>
            </trkseg></trk><wpt lat="1" lon="2"><name>Stop</name></wpt></gpx>"""
        val read = features(parseGeoData(gpx, "a.gpx"))
        assertEquals(listOf("LineString", "Point"), read.map(::type))
        assertError("badKml") { parseGeoData("<kml><unclosed>", "a.kml") }
    }

    @Test
    fun appliesTheSizeCeiling() {
        assertError("tooLarge") { importGeoText("{}", MAX_IMPORT_BYTES + 1L, "a.geojson") }
    }

    @Test
    fun `a GPX with a doctype is refused`() {
        val gpx = "<?xml version=\"1.0\"?><!DOCTYPE gpx [<!ENTITY x \"y\">]><gpx><trk><trkseg><trkpt lat=\"1\" lon=\"2\"/></trkseg></trk></gpx>"
        try {
            importGeoBytes(gpx.toByteArray(), "a.gpx")
            fail("expected the doctype to be refused")
        } catch (e: GeoImportError) {
            assertEquals("badGpx", e.message)
        }
    }
}
