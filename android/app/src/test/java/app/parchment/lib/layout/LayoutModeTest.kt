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

    @Test fun floatingSheetIs360UnlessTheWindowIsNarrower() {
        assertEquals(360f, floatingSheetWidth(1280f, 12f), 0f)
        assertEquals(336f, floatingSheetWidth(360f, 12f), 0f)
    }

    @Test fun settingsDialogCapsAt1040By800() {
        assertEquals(720f to 540f, settingsDialogSize(800f, 600f))
        assertEquals(1040f to 800f, settingsDialogSize(1600f, 1000f))
    }
}
