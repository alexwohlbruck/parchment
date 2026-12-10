package app.parchment.lib.layout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutModeTest {
    @Test fun switchesAtMaterialBreakpoints() {
        assertEquals(LayoutMode.Phone, LayoutMode.forWidth(599.9f))
        assertEquals(LayoutMode.Medium, LayoutMode.forWidth(600f))
        assertEquals(LayoutMode.Medium, LayoutMode.forWidth(839f))
        assertEquals(LayoutMode.Expanded, LayoutMode.forWidth(840f))
        assertFalse(LayoutMode.Phone.wide)
        assertTrue(LayoutMode.Medium.wide)
    }

    @Test fun mediumPanelIsFortyPercentBetween320And400() {
        assertEquals(320f, sidePanelWidth(LayoutMode.Medium, 600f), 0f)
        assertEquals(328f, sidePanelWidth(LayoutMode.Medium, 820f), 0.01f)
        assertEquals(400f, sidePanelWidth(LayoutMode.Medium, 1200f), 0f)
    }

    @Test fun expandedPanelIsThirtyTwoPercentBetween360And412() {
        assertEquals(360f, sidePanelWidth(LayoutMode.Expanded, 900f), 0f)
        assertEquals(384f, sidePanelWidth(LayoutMode.Expanded, 1200f), 0.01f)
        assertEquals(412f, sidePanelWidth(LayoutMode.Expanded, 1600f), 0f)
    }

    @Test fun settingsDialogCapsAt1040By800() {
        assertEquals(720f to 540f, settingsDialogSize(800f, 600f))
        assertEquals(1040f to 800f, settingsDialogSize(1600f, 1000f))
    }
}
