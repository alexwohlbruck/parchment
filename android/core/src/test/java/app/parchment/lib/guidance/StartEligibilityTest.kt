package app.parchment.lib.guidance

import app.parchment.lib.geo.projectLatLng
import app.parchment.lib.guidance.NavRouteFixtures.polyline
import app.parchment.types.Coordinates
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web's start-eligibility.test.ts. */
class StartEligibilityTest {
    private val now = 1_800_000_000_000L
    private val drive = RouteSegment("driving", polyline(0.0 to 2000.0))
    private val walk = RouteSegment("walking", polyline(90.0 to 500.0, origin = drive.geometry.last()))
    private val ride = RouteSegment("transit", polyline(0.0 to 8000.0, origin = walk.geometry.last()))

    private fun fix(position: Coordinates = drive.geometry[0], accuracy: Double = 10.0, at: Long = now) = PositionFix(position, accuracy, at)

    /** A point [metres] east (negative: west) of the drive, [along] metres up it. */
    private fun besideDrive(metres: Double, along: Double = 1000.0) =
        projectLatLng(projectLatLng(drive.geometry[0], along, 0.0, 1.0), metres, 90.0, 1.0)

    @Test
    fun `navigates from anywhere along the route, not just its start`() {
        assertEquals(StartEligibility.Navigate, startEligibility(listOf(drive), fix(besideDrive(50.0, 1500.0)), now))
    }

    @Test
    fun `previews when the traveller is away from every part of the route`() {
        assertEquals(StartEligibility.Preview, startEligibility(listOf(drive), fix(besideDrive(400.0)), now))
    }

    @Test
    fun `sizes the corridor by mode`() {
        val position = projectLatLng(walk.geometry[10], 120.0, 0.0, 1.0)
        assertEquals(StartEligibility.Preview, startEligibility(listOf(walk), fix(position), now))
        assertEquals(StartEligibility.Navigate, startEligibility(listOf(walk.copy(mode = "driving")), fix(position), now))
    }

    @Test
    fun `poor accuracy widens the corridor up to a cap`() {
        assertEquals(StartEligibility.Navigate, startEligibility(listOf(drive), fix(besideDrive(200.0), 80.0), now))
        assertEquals(StartEligibility.Preview, startEligibility(listOf(drive), fix(besideDrive(400.0), 1000.0), now))
        assertEquals(175.0, corridorMeters("walking", 5000.0), 0.0)
    }

    @Test
    fun `any segment of a multimodal trip counts, transit rides included`() {
        val onRide = projectLatLng(ride.geometry[300], 30.0, 90.0, 1.0)
        assertEquals(StartEligibility.Navigate, startEligibility(listOf(drive, walk, ride), fix(onRide), now))
    }

    @Test
    fun `is unknown without a fix, or with a stale one`() {
        assertEquals(StartEligibility.Unknown, startEligibility(listOf(drive), null, now))
        assertEquals(StartEligibility.Unknown, startEligibility(listOf(drive), fix(besideDrive(5000.0), 10.0, now - STALE_FIX_MS - 1), now))
    }

    @Test
    fun `follows a fix inside the corridor`() {
        assertEquals(JoinPlan.OnRoute, joinPlan(listOf(drive), fix(besideDrive(20.0))))
    }

    @Test
    fun `plans a way onto the nearest segment within reach`() {
        assertEquals(JoinPlan.Join(0), joinPlan(listOf(drive, walk), fix(besideDrive(-1500.0))))
    }

    @Test
    fun `waits when the route is too far to join`() {
        assertTrue(joinPlan(listOf(drive), fix(besideDrive(20_000.0))) is JoinPlan.Away)
    }

    @Test
    fun `cannot plan onto a transit ride`() {
        val offRide = projectLatLng(ride.geometry[400], 1500.0, 90.0, 1.0)
        assertTrue(joinPlan(listOf(drive, walk, ride), fix(offRide)) is JoinPlan.Away)
    }
}
