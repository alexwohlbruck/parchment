package app.parchment.lib.transit

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// The server's same-run.test.ts.

class SameRunTest {
    @Test
    fun `matches a vehicle by the trip id inside the timetable id`() {
        assertTrue(sameRun("20261015_19:00_5_A123", "5_A123"))
        assertFalse(sameRun("20261015_19:00_5_A123", "5_A12"))
    }

    @Test
    fun `matches a subway train that drops the shape suffix`() {
        assertTrue(sameRun("20261126_09:05_5_054550_A..S57R", "5_054550_A..S"))
        assertTrue(sameRun("054550_A..S57R", "054550_A..S"))
        assertFalse(sameRun("20261126_09:05_5_054550_A..S57R", "5_054550_A..N"))
        assertFalse(sameRun("20261126_09:05_5_054550_A..S57R", "5_054600_A..S"))
    }
}
