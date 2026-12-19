package app.parchment.lib.directions

import app.parchment.lib.color.adjustLightness
import org.junit.Assert.assertEquals
import org.junit.Test

class SegmentColorsTest {
    @Test fun anAccentRecoloursOnlyPlainDriving() {
        assertEquals(SegmentColors("#6750a4", adjustLightness("#6750a4", -12.0)), segmentColors("driving", null, accent = "#6750a4"))
        assertEquals(SegmentColors(getSegmentColor("walking", null), getSegmentCaseColor("walking", null)), segmentColors("walking", null, accent = "#6750a4"))
        assertEquals(getSegmentColor("driving", "ff0000"), segmentColors("driving", "ff0000", accent = "#6750a4").main)
        assertEquals(getTravelModeColor("driving"), segmentColors("driving", null).main)
    }
}
