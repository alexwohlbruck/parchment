package app.parchment.lib.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLayoutTest {
    private val bookHinge = Hinge(left = 336f, top = 0f, right = 340f, bottom = 841f, vertical = true, separating = true)
    private val tableHinge = Hinge(left = 0f, top = 336f, right = 841f, bottom = 340f, vertical = false, separating = true)

    @Test fun phonesSmallAndZoomedStayOnThePhoneLayout() {
        assertEquals(LayoutMode.Phone, screenLayout(360f, 640f).mode)
        assertEquals(LayoutMode.Phone, screenLayout(300f, 560f).mode)
        assertEquals(LayoutMode.Phone, screenLayout(MIN_WIDTH_DP, 600f).mode)
        assertEquals(LayoutMode.Phone, screenLayout(350f, 870f).mode)
    }

    @Test fun narrowBelow340() {
        assertTrue(screenLayout(300f, 560f).narrow)
        assertFalse(screenLayout(340f, 640f).narrow)
    }

    @Test fun tilesTakeOneColumnWhenNarrowOrAtLargeText() {
        assertEquals(2, screenLayout(360f, 640f).tileColumns(1f, 1.5f))
        assertEquals(1, screenLayout(320f, 640f).tileColumns(1f, 1.5f))
        assertEquals(1, screenLayout(360f, 640f).tileColumns(1.5f, 1.5f))
    }

    @Test fun aPhoneOnItsSideFloatsTheCardOverHalfTheWindowAtMost() {
        val layout = screenLayout(640f, 360f)
        assertEquals(LayoutMode.Landscape, layout.mode)
        assertTrue(layout.mode.floating)
        assertFalse(layout.mode.wide)
        assertEquals(308f, layout.cardWidth(12f), 0f)
        assertEquals(360f, screenLayout(915f, 412f).cardWidth(12f), 0f)
    }

    @Test fun flipCoverScreensAreTheCoverLayout() {
        assertEquals(LayoutMode.Cover, screenLayout(260f, 300f).mode)
        assertEquals(LayoutMode.Cover, screenLayout(370f, 400f).mode)
        assertEquals(LayoutMode.Cover, screenLayout(400f, 370f).mode)
        assertFalse(isCoverScreen(360f, 640f))
        assertFalse(isCoverScreen(640f, 360f))
    }

    @Test fun anOpenFoldWithNoSeparatingHingeIsTheWideLayout() {
        val flat = Hinge(336f, 0f, 336f, 841f, vertical = true, separating = false)
        val layout = screenLayout(673f, 841f, listOf(flat))
        assertEquals(LayoutMode.Medium, layout.mode)
        assertNull(layout.bookHinge)
        assertEquals(360f, layout.cardWidth(12f), 0f)
    }

    @Test fun bookPostureKeepsTheCardInTheStartHalfAndTheMapPastTheHinge() {
        val layout = screenLayout(673f, 841f, listOf(bookHinge))
        assertEquals(LayoutMode.Medium, layout.mode)
        assertEquals(312f, layout.cardWidth(12f), 0f)
        assertEquals(340f, layout.cardEnd(12f), 0f)
    }

    @Test fun aSpannedDualScreenIsBookPosture() {
        val duo = Hinge(540f, 0f, 574f, 720f, vertical = true, separating = true)
        val layout = screenLayout(1114f, 720f, listOf(duo))
        assertTrue(layout.mode.wide)
        assertEquals(516f, layout.cardWidth(12f), 0f)
    }

    @Test fun tabletopPutsTheMapAboveTheHingeAndTheSheetBelow() {
        val layout = screenLayout(841f, 673f, listOf(tableHinge), tabletop = true)
        assertEquals(LayoutMode.Tabletop, layout.mode)
        assertFalse(layout.mode.floating)
        assertEquals(336f, layout.mapBottom!!, 0f)
        assertEquals(340f, layout.sheetTop!!, 0f)
    }

    @Test fun aFlatHorizontalFoldIsNotTabletop() {
        val flat = tableHinge.copy(separating = false)
        assertEquals(LayoutMode.Expanded, screenLayout(841f, 673f, listOf(flat)).mode)
    }
}
