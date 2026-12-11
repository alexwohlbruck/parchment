package app.parchment.lib.transit

import app.parchment.lib.directions.webTranslate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

// The web's lib/transit/route-type.test.ts, with portolan-class.ts's mode classes.

class RouteTypeTest {
    private val t = webTranslate()

    @Test
    fun `a bullet prints the short name, a bullet-sized long name, or the mode`() {
        assertEquals("6", getRouteBulletLabel("6", "Lexington Av Local", 1, t))
        assertEquals("Tram", getRouteBulletLabel("", "Roosevelt Island Aerial Tramway", 5, t))
        assertEquals("Tram", getRouteBulletLabel(null, "Roosevelt Island Aerial Tramway", 5, t))
        assertEquals("RW", getRouteBulletLabel(null, "RW", 4, t))
        assertEquals("Ferry", getRouteBulletLabel(null, "South Brooklyn", 4, t))
        assertEquals("Ferry", getRouteBulletLabel("   ", "East River", 4, t))
        assertEquals("Vehicle", getRouteBulletLabel(null, null, 99, t))
    }

    @Test
    fun `route type keys, basic and extended`() {
        val cases = mapOf(0 to "tram", 1 to "subway", 2 to "rail", 3 to "bus", 4 to "ferry", 5 to "tram", 6 to "tram", 7 to "tram",
            401 to "subway", 109 to "rail", 711 to "bus", 1200 to "ferry", 11 to "bus", 12 to "rail", 99 to "vehicle")
        cases.forEach { (type, key) -> assertEquals("$type", key, getRouteTypeKey(RouteTypeValue.Gtfs(type))) }
        assertEquals("vehicle", getRouteTypeKey(null))
    }

    @Test
    fun `the planner's names map to keys`() {
        val cases = mapOf("tram" to "tram", "subway" to "subway", "rail" to "rail", "bus" to "bus", "ferry" to "ferry",
            "cable_tram" to "tram", "aerial_lift" to "tram", "funicular" to "tram", "trolleybus" to "bus", "monorail" to "rail")
        cases.forEach { (name, key) -> assertEquals(name, key, getRouteTypeKey(RouteTypeValue.Planner(name))) }
    }

    @Test
    fun `gtfs route types name the planner's mode`() {
        val cases = mapOf(0 to "tram", 1 to "subway", 2 to "rail", 3 to "bus", 4 to "ferry", 11 to "trolleybus", 12 to "monorail",
            109 to "rail", 401 to "subway", 1300 to "aerial_lift")
        cases.forEach { (type, name) -> assertEquals("$type", name, gtfsRouteType(type)) }
    }

    @Test
    fun `portolan classes`() {
        assertEquals("metro", portolanClassOf(RouteTypeValue.Gtfs(1)))
        assertEquals("regional", portolanClassOf(RouteTypeValue.Gtfs(109)))
        assertEquals("monorail", portolanClassOf(RouteTypeValue.Gtfs(405)))
        assertEquals("bus", portolanClassOf(RouteTypeValue.Gtfs(711)))
        assertEquals("metro", portolanClassOf(RouteTypeValue.Planner("subway")))
        assertNull(portolanClassOf(RouteTypeValue.Gtfs(99)))
        assertNull(portolanClassOf(null))
    }
}
