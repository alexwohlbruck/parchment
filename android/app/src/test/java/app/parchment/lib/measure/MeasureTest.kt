package app.parchment.lib.measure

import app.parchment.lib.geo.haversineMeters
import app.parchment.lib.map.interaction.PlacementMode
import app.parchment.lib.map.interaction.placementModeFor
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.PI

private fun at(lng: Double, lat: Double) = Coordinates(lat, lng)
private val project: Project = { ScreenPoint(it.lng * 100, it.lat * 100) }
private fun click(lng: Double, lat: Double) = MeasureClick(at(lng, lat), ScreenPoint(lng * 100, lat * 100))
private val US = Locale.US

class MeasureTest {
    @Test
    fun `a closed path needs three points ending on the first`() {
        val a = at(0.0, 0.0)
        val b = at(1.0, 0.0)
        val c = at(1.0, 1.0)
        assertFalse(isClosedPath(listOf(a, a)))
        assertFalse(isClosedPath(listOf(a, b, c)))
        assertTrue(isClosedPath(listOf(a, b, c, at(1e-10, 0.0))))
    }

    @Test
    fun `sums segment lengths`() {
        val a = at(0.0, 0.0)
        val b = at(0.001, 0.0)
        val c = at(0.001, 0.001)
        val expected = haversineMeters(a.lat, a.lng, b.lat, b.lng) + haversineMeters(b.lat, b.lng, c.lat, c.lng)
        assertEquals(expected, pathLengthMeters(listOf(a, b, c)), 1e-5)
    }

    @Test
    fun `area is zero below three points and closes an open ring`() {
        assertEquals(0.0, polygonAreaSquareMeters(emptyList()), 0.0)
        assertEquals(0.0, polygonAreaSquareMeters(listOf(at(0.0, 0.0), at(1.0, 0.0))), 0.0)
        val open = listOf(at(-122.42, 37.77), at(-122.41, 37.77), at(-122.415, 37.78))
        assertTrue(polygonAreaSquareMeters(open) > 0)
        assertEquals(polygonAreaSquareMeters(open), polygonAreaSquareMeters(open + open.first()), 1e-6)
    }

    @Test
    fun `area matches turf's for a known square`() {
        val square = listOf(at(-0.01, -0.01), at(0.01, -0.01), at(0.01, 0.01), at(-0.01, 0.01), at(-0.01, -0.01))
        assertEquals(4_945_738.3, polygonAreaSquareMeters(square), 0.1)
    }

    @Test
    fun `circle formulas match 2πr and πr²`() {
        assertEquals(2 * PI * 1000, circleCircumferenceMeters(1000.0), 1e-5)
        assertEquals(PI * 1000 * 1000, circleAreaSquareMeters(1000.0), 1e-5)
    }

    @Test
    fun `a circle ring is closed with every point at the radius`() {
        val center = at(-80.8431, 35.2271)
        val ring = circleRing(center, 500.0)
        assertEquals(65, ring.size)
        assertEquals(ring.first(), ring.last())
        ring.forEach { assertEquals(500.0, haversineMeters(center.lat, center.lng, it.lat, it.lng), 1.0) }
    }

    @Test
    fun `closes the loop within the threshold of the first point`() {
        val points = listOf(at(0.0, 0.0), at(1.0, 0.0), at(1.0, 1.0))
        assertTrue(shouldCloseLoop(points, MeasureClick(at(0.0, 0.0), ScreenPoint(5.0, 0.0)), project, 12.0))
        assertFalse(shouldCloseLoop(points, MeasureClick(at(0.5, 0.5), ScreenPoint(100.0, 100.0)), project, 12.0))
    }

    @Test
    fun `finds the segment to insert into near it, and none far away`() {
        val points = listOf(at(0.0, 0.0), at(1.0, 0.0))
        val near = findSegmentToInsert(points, MeasureClick(at(0.5, 0.0), ScreenPoint(50.0, 2.0)), project, 12.0)
        assertNotNull(near)
        assertEquals(0, near!!.segmentIndex)
        assertEquals(0.5, near.point.lng, 1e-5)
        assertNull(findSegmentToInsert(points, MeasureClick(at(0.5, 1.0), ScreenPoint(50.0, 200.0)), project, 12.0))
    }

    @Test
    fun `formats with the unit that suits the size`() {
        assertEquals("500 m", formatMeasureDistance(500.0, MeasureSystem.Metric, US))
        assertEquals("0.42 m", formatMeasureDistance(0.42, MeasureSystem.Metric, US))
        assertEquals("1.24 km", formatMeasureDistance(1240.0, MeasureSystem.Metric, US))
        assertEquals("1.24 mi", formatMeasureDistance(1995.6, MeasureSystem.Imperial, US))
        assertEquals("328 ft", formatMeasureDistance(100.0, MeasureSystem.Imperial, US))
        assertEquals("10,000 m²", formatMeasureArea(10_000.0, MeasureSystem.Metric, US))
        assertEquals("1.24 ac", formatMeasureArea(5_000.0, MeasureSystem.Imperial, US))
        assertEquals("0", formatMeasureDistance(0.0, MeasureSystem.Metric, US))
    }

    @Test
    fun `formats in a fixed unit when cycled`() {
        assertEquals("1,094 yd", formatMeasureInUnit(1000.0, MeasureUnit.Yards, US))
        assertEquals("0.01 km²", formatMeasureInUnit(10_000.0, MeasureUnit.SquareKilometers, US))
        assertEquals("1.5 km", formatMeasureInUnit(1500.0, MeasureUnit.Kilometers, US))
    }

    @Test
    fun `numbers follow the locale`() {
        assertEquals("1,24 km", formatMeasureDistance(1240.0, MeasureSystem.Metric, Locale.forLanguageTag("es-ES")))
    }

    @Test
    fun `a mouse places by tap, a finger or stylus by crosshair`() {
        assertEquals(PlacementMode.Tap, placementModeFor(true))
        assertEquals(PlacementMode.Crosshair, placementModeFor(false))
        assertEquals(PlacementMode.Crosshair, placementModeFor(null))
        assertEquals(PlacementMode.Tap, placementModeFor(null, mouseAttached = true))
    }
}
