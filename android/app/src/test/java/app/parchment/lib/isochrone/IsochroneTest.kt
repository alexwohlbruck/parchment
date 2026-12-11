package app.parchment.lib.isochrone

import app.parchment.types.Coordinates
import app.parchment.types.IsochroneFeature
import app.parchment.types.IsochroneFeatureProperties
import app.parchment.types.IsochroneGeometry
import app.parchment.types.IsochroneMode
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun squareRing(half: Double) = listOf(
    Coordinates(-half, -half), Coordinates(-half, half), Coordinates(half, half), Coordinates(half, -half), Coordinates(-half, -half),
)

private fun square(half: Double) = IsochroneGeometry(
    "Polygon",
    Json.parseToJsonElement("[[[-$half,-$half],[$half,-$half],[$half,$half],[-$half,$half],[-$half,-$half]]]"),
)

private fun contour(seconds: Double, geometry: IsochroneGeometry?, bucket: Int = 0, stops: Int? = null) =
    IsochroneFeature(IsochroneFeatureProperties(seconds, seconds / 60, bucket, stops), geometry)

private fun areaOf(half: Double) = polygonsArea(listOf(listOf(squareRing(half))))

class IsochroneTest {
    private val nested = listOf(contour(600.0, square(0.01), 0), contour(1200.0, square(0.02), 1), contour(1800.0, square(0.03), 2))

    @Test
    fun `spaces contours evenly from zero, in seconds`() {
        assertEquals(listOf(600L, 1200L, 1800L), contourDurations(30, 3))
        assertEquals(listOf(900L), contourDurations(15, 1))
        assertEquals(listOf(1000L, 2000L, 3000L), contourDurations(50, 3))
        assertEquals(emptyList<Long>(), contourDurations(30, 0))
        BAND_COUNTS.forEach { bands ->
            val durations = contourDurations(MAX_CONTOUR_MINUTES, bands)
            durations.forEachIndexed { i, d -> assertEquals(durations[0] * (i + 1), d) }
        }
    }

    @Test
    fun `opacity fades from the innermost band outward, within a legible range`() {
        val five = bandOpacities(5)
        five.zipWithNext().forEach { (a, b) -> assertTrue(b < a) }
        assertEquals(bandOpacities(3)[0], bandOpacities(1)[0], 0.0)
        bandOpacities(8).forEach { assertTrue(it > 0.1 && it <= 0.5) }
    }

    @Test
    fun `never offers more minutes than the API allows`() {
        assertEquals(MAX_CONTOUR_MINUTES, maxMinutesForMode(IsochroneMode.Walk))
        assertEquals(MAX_CONTOUR_MINUTES, maxMinutesForMode(IsochroneMode.Car))
        assertTrue(maxMinutesForMode(IsochroneMode.Transit) in MIN_CONTOUR_MINUTES..120)
    }

    @Test
    fun `cuts nested contours into disjoint rings that add up to the outermost`() {
        val bands = toIsochroneBands(nested)
        assertEquals(3, bands.size)
        assertEquals(areaOf(0.01), bands[0].areaSquareMeters, 10.0)
        assertEquals(areaOf(0.02) - areaOf(0.01), bands[1].areaSquareMeters, 10.0)
        assertEquals(areaOf(0.03) - areaOf(0.02), bands[2].areaSquareMeters, 10.0)
        assertEquals(areaOf(0.03), bands.sumOf { it.areaSquareMeters }, 10.0)
        assertEquals(areaOf(0.01), bands[0].reachableAreaSquareMeters, 10.0)
        assertEquals(areaOf(0.03), bands[2].reachableAreaSquareMeters, 10.0)
        assertTrue(bands[2].polygons.toGeometry().intersection(bands[0].polygons.toGeometry()).area < 1e-12)
    }

    @Test
    fun `orders bands by duration whatever order they arrive in`() {
        val bands = toIsochroneBands(listOf(nested[2], nested[0], nested[1]))
        assertEquals(listOf(600.0, 1200.0, 1800.0), bands.map { it.durationSeconds })
        assertEquals(listOf(0, 1, 2), bands.map { it.bucket })
        assertTrue(bands[0].opacity > bands[2].opacity)
    }

    @Test
    fun `skips empty contours, and handles one`() {
        val skipped = toIsochroneBands(listOf(contour(600.0, null), contour(1200.0, square(0.02), 1)))
        assertEquals(listOf(1200.0), skipped.map { it.durationSeconds })
        val one = toIsochroneBands(listOf(contour(900.0, square(0.02))))
        assertEquals(one[0].reachableAreaSquareMeters, one[0].areaSquareMeters, 10.0)
        assertEquals(emptyList<IsochroneBand>(), toIsochroneBands(emptyList()))
    }

    @Test
    fun `carries transit stop counts through`() {
        assertEquals(42, toIsochroneBands(listOf(contour(1200.0, square(0.02), stops = 42)))[0].stops)
    }

    @Test
    fun `a failed difference keeps the whole contour`() {
        val bands = toIsochroneBands(nested) { _, _ -> throw IllegalArgumentException() }
        assertEquals(listOf(areaOf(0.01), areaOf(0.02), areaOf(0.03)).map { it.toLong() / 100 }, bands.map { it.areaSquareMeters.toLong() / 100 })
    }

    @Test
    fun `draws the outermost band first`() {
        assertEquals(listOf(2, 1, 0), bandsOutermostFirst(toIsochroneBands(nested)).map { it.bucket })
    }
}
