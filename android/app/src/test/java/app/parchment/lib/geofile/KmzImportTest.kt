package app.parchment.lib.geofile

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.serialization.json.JsonArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class KmzImportTest {
    private val kml = """<kml><Document><Placemark><name>Pier</name><Point><coordinates>-73.99,40.70</coordinates></Point></Placemark></Document></kml>"""

    private fun zip(vararg entries: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip -> entries.forEach { (name, text) -> zip.putNextEntry(ZipEntry(name)); zip.write(text.toByteArray()); zip.closeEntry() } }
    }.toByteArray()

    @Test
    fun `a KMZ reads the KML inside it`() {
        val result = importGeoBytes(zip("__MACOSX/doc.kml" to "junk", "files/doc.kml" to kml), "Harbor.kmz")
        assertEquals(GeoFormat.Kml, result.format)
        assertEquals("Harbor", baseName(result.filename))
        assertEquals(1, (result.collection["features"] as JsonArray).size)
    }

    @Test
    fun `a KMZ without KML says so`() {
        val error = assertThrows(GeoImportError::class.java) { importGeoBytes(zip("readme.txt" to "hi"), "Harbor.kmz") }
        assertEquals("badKml", error.key)
    }

    @Test
    fun `plain files read as text and non-zips have no entries`() {
        assertEquals(GeoFormat.Kml, importGeoBytes(kml.toByteArray(), "pier.kml").format)
        assertNull(firstZipEntry(kml.toByteArray(), "kml"))
    }
}
