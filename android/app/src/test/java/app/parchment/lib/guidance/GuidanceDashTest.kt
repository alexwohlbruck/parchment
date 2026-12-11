package app.parchment.lib.guidance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuidanceDashTest {
    @Test fun columnIsTheWebsMinOf26RemAnd44Vw() {
        assertEquals(416f, GuidanceDash.columnWidth(1366f), 0.001f)
        assertEquals(416f, GuidanceDash.columnWidth(1280f), 0.001f)
        assertEquals(396f, GuidanceDash.columnWidth(900f), 0.001f)
        assertEquals(352f, GuidanceDash.columnWidth(800f), 0.001f)
    }

    @Test fun contentSitsInsideTheStartInset() {
        assertEquals(400f, GuidanceDash.contentWidth(1366f, 0f), 0f)
        assertEquals(376f, GuidanceDash.contentWidth(1366f, 24f), 0f)
    }

    @Test fun roomyFrom600Tall() {
        assertTrue(GuidanceDash.isRoomy(1024f))
        assertTrue(GuidanceDash.isRoomy(600f))
        assertFalse(GuidanceDash.isRoomy(500f))
    }

    @Test fun openSheetStopsShortOfTheBanner() {
        assertEquals(728f, GuidanceDash.expandedHeight(1024f, 240f, 20f, mapPanel = false), 0f)
    }

    @Test fun mapPanelsLeaveTheRestOfTheWindowForTheMap() {
        assertEquals(1024f * 0.6f, GuidanceDash.expandedHeight(1024f, 240f, 20f, mapPanel = true), 0.001f)
    }

    @Test fun openSheetKeepsAUsableHeightUnderATallBanner() {
        assertEquals(160f, GuidanceDash.expandedHeight(500f, 420f, 0f, mapPanel = false), 0f)
    }
}
