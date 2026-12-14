package app.parchment.lib.streetview

import app.parchment.lib.layout.Hinge
import app.parchment.lib.layout.screenLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreetViewFramesTest {
    private val none = Frame(0f, 0f, 0f, 0f)

    @Test fun `an upright phone's inset spans the width under the status bar at 16 by 9`() {
        val frames = streetViewFrames(screenLayout(412f, 915f), Frame(0f, 52f, 0f, 24f))
        assertEquals(Frame(8f, 60f, 404f, 60f + 396f * 9f / 16f), frames.inset)
        assertEquals(Frame(0f, 52f, 412f, 891f), frames.controls)
    }

    @Test fun `a phone on its side gets a corner card clear of the cutout that leaves the imagery most of the height`() {
        val frames = streetViewFrames(screenLayout(915f, 412f), Frame(52f, 24f, 48f, 0f))
        assertEquals(60f, frames.inset.left)
        assertEquals(32f, frames.inset.top)
        assertTrue(frames.inset.bottom <= 206f)
        assertEquals(16f / 9f, frames.inset.width / frames.inset.height, 0.01f)
    }

    @Test fun `a tablet's inset is a card at most 360 wide`() {
        val frames = streetViewFrames(screenLayout(1280f, 800f), none)
        assertEquals(Frame(8f, 8f, 368f, 8f + 360f * 9f / 16f), frames.inset)
    }

    @Test fun `a book fold keeps the inset in the start half and the controls past the hinge`() {
        val hinge = Hinge(420f, 0f, 424f, 900f, vertical = true, separating = true)
        val frames = streetViewFrames(screenLayout(844f, 900f, listOf(hinge)), none)
        assertTrue(frames.inset.right <= hinge.left)
        assertEquals(424f, frames.controls.left)
    }

    @Test fun `a tabletop fold keeps the inset above the hinge`() {
        val hinge = Hinge(0f, 400f, 900f, 404f, vertical = false, separating = true)
        val frames = streetViewFrames(screenLayout(900f, 804f, listOf(hinge), tabletop = true), Frame(0f, 300f, 0f, 0f))
        assertEquals(392f, frames.inset.bottom, 0.01f)
    }

    @Test fun `a flat fold keeps the controls past its crease`() {
        val crease = Hinge(420f, 0f, 424f, 900f, vertical = true, separating = false)
        val frames = streetViewFrames(screenLayout(844f, 900f, listOf(crease)), none)
        assertEquals(424f, frames.controls.left)
        assertEquals(Frame(8f, 8f, 368f, 8f + 360f * 9f / 16f), frames.inset)
    }

    @Test fun `an open foldable that hides its crease keeps the controls in the end half`() {
        val frames = streetViewFrames(screenLayout(844f, 900f, foldable = true), none)
        assertEquals(422f, frames.controls.left)
    }

    @Test fun `a folded foldable and a tablet centre the controls`() {
        assertEquals(0f, streetViewFrames(screenLayout(412f, 915f, foldable = true), none).controls.left)
        assertEquals(0f, streetViewFrames(screenLayout(1280f, 800f), none).controls.left)
    }
}
