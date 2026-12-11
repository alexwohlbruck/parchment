package app.parchment.lib.place

import app.parchment.router.Route
import app.parchment.types.Address
import app.parchment.types.AttributedValue
import app.parchment.types.ContactInfo
import app.parchment.types.Coordinates
import app.parchment.types.Place
import app.parchment.types.PlaceGeometry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The web's address-lines, place-details, place-route, poi-place and place-geometry-geojson tests. */
class PlaceLibTest {
    private val structured = Address(street1 = "1 Main St", locality = "Springfield", region = "IL", postalCode = "62701")
    private val formattedOnly = Address(formatted = "1 Main St, Springfield, IL")

    @Test fun `address lines`() {
        assertEquals("1 Main St", getAddressDisplay(structured))
        assertEquals("Springfield, IL 62701", getAddressSecondary(structured))
        assertEquals("Springfield", getAddressSecondary(Address(street1 = "x", locality = "Springfield")))
        assertEquals(formattedOnly.formatted, getAddressDisplay(formattedOnly))
        assertEquals("", getAddressSecondary(formattedOnly))
        assertEquals("1 Main St, Springfield, IL, 62701", getFullAddress(structured))
        assertEquals("as given", getFullAddress(structured.copy(formatted = "as given")))
        assertEquals("", getAddressDisplay(null))
        assertEquals("", getAddressSecondary(null))
        assertEquals("", getFullAddress(null))
    }

    @Test fun `wifi status`() {
        assertNull(getWifiStatus(emptyMap()))
        assertNull(getWifiStatus(mapOf("internet_access" to "no")))
        fun key(vararg tags: Pair<String, String>) = getWifiStatus(tags.toMap())?.labelKey
        assertEquals("place.details.wifi.available", key("internet_access" to "wlan"))
        assertEquals("place.details.wifi.free", key("internet_access" to "free"))
        assertEquals("place.details.wifi.free", key("internet_access" to "wlan", "internet_access:fee" to "no"))
        assertEquals("place.details.wifi.customers", key("internet_access" to "customers"))
        assertEquals("place.details.wifi.paid", key("internet_access" to "wlan", "internet_access:fee" to "yes"))
        val status = getWifiStatus(mapOf("internet_access" to "wlan", "internet_access:ssid" to "Cafe", "internet_access:password" to "beans"))!!
        assertEquals("Cafe", status.ssid)
        assertEquals("beans", status.password)
    }

    @Test fun `website label drops the scheme, www and trailing slash`() {
        assertEquals("bryantpark.org", websiteLabel("https://bryantpark.org/"))
        assertEquals("example.com/menu", websiteLabel("http://www.example.com/menu/"))
        assertEquals("example.com", websiteLabel("example.com"))
    }

    @Test fun `cuisines and websites`() {
        assertEquals(listOf("Coffee shop", "Italian"), parseCuisines("coffee_shop;italian"))
        assertNull(parseCuisines(null))
        val single = Place("x", contactInfo = ContactInfo(website = AttributedValue("https://a.example")))
        assertEquals(listOf("https://a.example"), placeWebsites(single))
        val many = single.copy(contactInfo = single.contactInfo.copy(websites = AttributedValue(listOf("https://b.example", "https://c.example"))))
        assertEquals(listOf("https://b.example", "https://c.example"), placeWebsites(many))
        assertEquals(emptyList<String>(), placeWebsites(null))
    }

    @Test fun `place routes from ids`() {
        assertEquals(Route.Place("node", "123"), getPlaceRouteFromExternalIds(mapOf("osm" to "node/123")))
        assertEquals(Route.Place("way", "456"), getPlaceRouteFromExternalIds(mapOf("osm" to "way/456")))
        assertEquals(Route.Place("relation", "789"), getPlaceRouteFromExternalIds(mapOf("osm" to "relation/789")))
        assertEquals(Route.Place("node", "123"), getPlaceRouteFromExternalIds(mapOf("google" to "abc", "osm" to "node/123")))
        assertEquals(Route.PlaceCoords(35.2271, -80.8431), getPlaceRouteFromExternalIds(mapOf("coords" to "35.2271/-80.8431")))
        val pelias = "openaddresses:address:us/nc/mecklenburg:9944f712"
        assertEquals(Route.PlaceProvider("pelias", pelias), getPlaceRouteFromExternalIds(mapOf("pelias" to pelias)))
        assertNull(getPlaceRouteFromExternalIds(emptyMap()))
        assertNull(getPlaceRouteFromExternalIds(null))
        assertEquals(Route.TransitRoute("5", "7"), getPlaceRoute("transit-route/5:7"))
        assertEquals(Route.TransitRoute("mta", "A:express"), getPlaceRoute("transit-route/mta:A:express"))
        assertEquals(Route.PlaceProvider("google", "ChIJ123"), getPlaceRoute("ChIJ123"))
        assertEquals(Route.Place("relation", "123"), getPlaceRoute("relation/123"))
    }

    @Test fun `each place route asks for its place`() {
        assertEquals(PlaceLookup(mapOf("source" to "osm", "id" to "node/1"), "osm/node/1"), placeLookup(Route.Place("node", "1")))
        assertEquals(PlaceLookup(mapOf("lat" to "35.2271", "lng" to "-80.8431"), "coords/35.2271/-80.8431"), placeLookup(Route.PlaceCoords(35.2271, -80.8431)))
        assertEquals(mapOf("name" to "Cafe", "lat" to "1.5", "lng" to "2"), placeLookup(Route.PlaceLocation("Cafe", 1.5, 2.0))?.params)
        assertEquals(PlaceLookup(mapOf("source" to "google", "id" to "abc"), "google/abc"), placeLookup(Route.PlaceProvider("google", "abc")))
    }

    @Test fun `poi partial place`() {
        val at = Coordinates(40.75, -73.99)
        val place = poiPartialPlace(TappedPoi("node", 42, "Joe Coffee"), at, "2026-03-02T15:00:00.000Z")
        assertEquals("osm/node/42", place.id)
        assertEquals(mapOf("osm" to "node/42"), place.externalIds)
        assertEquals(AttributedValue<String?>("Joe Coffee", "osm", "2026-03-02T15:00:00.000Z"), place.name)
        assertEquals(PlaceGeometry("point", at), place.geometry?.value)
        assertEquals("poi", place.placeType?.value)
        assertNull(poiPartialPlace(TappedPoi("way", 7, null), at, "t").name)
    }

    private fun place(geometry: String) = Json { ignoreUnknownKeys = true }.decodeFromString<Place>(
        """{"id":"osm/way/1","name":{"value":"Park","sourceId":"osm"},"placeType":{"value":"Park","sourceId":"osm"},"geometry":{"value":$geometry,"sourceId":"osm"}}""",
    )

    private val square = """[{"lat":0,"lng":0},{"lat":0,"lng":1},{"lat":1,"lng":1}]"""

    private fun geometryOf(place: Place) = createGeometryGeoJSON(place)["features"]!!.jsonArray.first().jsonObject["geometry"].toString()

    @Test fun `close ring`() {
        assertEquals(listOf(listOf(0.0, 0.0), listOf(1.0, 0.0), listOf(1.0, 1.0), listOf(0.0, 0.0)), closeRing(listOf(listOf(0.0, 0.0), listOf(1.0, 0.0), listOf(1.0, 1.0))))
        assertEquals(3, closeRing(listOf(listOf(0.0, 0.0), listOf(1.0, 0.0), listOf(0.0, 0.0))).size)
        assertEquals(listOf(listOf(0.0, 0.0)), closeRing(listOf(listOf(0.0, 0.0))))
    }

    @Test fun `geometry geojson`() {
        assertEquals(EMPTY_FEATURE_COLLECTION, createGeometryGeoJSON(place("""{"type":"point","center":{"lat":0,"lng":0}}""")))
        assertEquals(EMPTY_FEATURE_COLLECTION, createGeometryGeoJSON(Place("x")))
        val line = place("""{"type":"linestring","center":{"lat":0,"lng":0},"nodes":$square}""")
        assertEquals("""{"type":"LineString","coordinates":[[0.0,0.0],[1.0,0.0],[1.0,1.0]]}""", geometryOf(line))
        assertEquals(
            """{"id":"osm/way/1","name":"Park","placeType":"Park","geometryType":"linestring"}""",
            createGeometryGeoJSON(line)["features"]!!.jsonArray.first().jsonObject["properties"].toString(),
        )
        val closed = "[[[0.0,0.0],[1.0,0.0],[1.0,1.0],[0.0,0.0]]]"
        assertEquals("""{"type":"Polygon","coordinates":$closed}""", geometryOf(place("""{"type":"polygon","center":{"lat":0,"lng":0},"rings":[$square],"nodes":[]}""")))
        assertEquals("""{"type":"Polygon","coordinates":$closed}""", geometryOf(place("""{"type":"polygon","center":{"lat":0,"lng":0},"nodes":$square}""")))
        assertEquals("""{"type":"MultiPolygon","coordinates":[$closed]}""", geometryOf(place("""{"type":"multipolygon","center":{"lat":0,"lng":0},"polygons":[[$square]]}""")))
        assertEquals("""{"type":"MultiPolygon","coordinates":[$closed]}""", geometryOf(place("""{"type":"multipolygon","center":{"lat":0,"lng":0},"polygons":[$square]}""")))
    }

}
