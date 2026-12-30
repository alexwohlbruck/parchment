package app.parchment.dev.battery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `battery-report.test.ts`. */
class BatteryReportTest {
    private fun reading(t: Long, level: Double? = 0.9, charging: Boolean = false, hidden: Boolean = false, fix: Long = 1000) =
        BatteryReport.Reading(t, level, charging, hidden, navigating = true, fixIntervalMs = fix)

    private val meta = BatteryReport.Meta("off", "test")

    @Test
    fun scalesTheDrainToTwentyMinutes() {
        assertEquals(6.0, BatteryReport.drainPer20Min(90.0, 87.0, 10 * 60_000)!!, 1e-9)
        assertNull(BatteryReport.drainPer20Min(90.0, 87.0, 0))
    }

    @Test
    fun reportsLevelsScaledDrainAndHowTheRunWasSpent() {
        val report = BatteryReport.report(
            listOf(reading(0, 0.9), reading(10 * 60_000, 0.88, hidden = true, fix = 3000), reading(20 * 60_000, 0.86, hidden = true, fix = 3000)),
            meta,
        )
        assertTrue(report.contains("20:00"))
        assertTrue(report.contains("Battery 90% → 86% (−4.0%) · 4.0% per 20 min"))
        assertTrue(report.contains("screen hidden 67%"))
        assertTrue(report.contains("Fix interval 1 s 33%, 3 s 67%"))
    }

    @Test
    fun saysWhenTheLevelIsUnavailableOrCharging() {
        assertTrue(BatteryReport.report(listOf(reading(0, level = null)), meta).contains("Battery level unavailable"))
        assertTrue(BatteryReport.report(listOf(reading(0, charging = true)), meta).contains("charging"))
    }
}
