package app.parchment.lib.map

import org.junit.Assert.assertEquals
import org.junit.Test

class ZoomVisibilityTest {
    @Test fun defaultFollowsTheLayout() {
        assertEquals(ZoomVisibility.Always, ZoomVisibility.from(null, wide = true))
        assertEquals(ZoomVisibility.Never, ZoomVisibility.from(null, wide = false))
    }

    @Test fun storedChoiceWinsOnEitherLayout() {
        assertEquals(ZoomVisibility.Never, ZoomVisibility.from("never", wide = true))
        assertEquals(ZoomVisibility.Always, ZoomVisibility.from("always", wide = false))
        assertEquals(ZoomVisibility.Always, ZoomVisibility.from("bogus", wide = true))
    }
}
