package app.parchment.lib.map

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MapKeysTest {
    @Test fun arrowsPanAndShiftArrowsTurnOrTilt() {
        assertEquals(MapKeyMove.Pan(-MAP_KEY_PAN, 0f), mapKeyMove(KeyEvent.KEYCODE_DPAD_LEFT, shift = false))
        assertEquals(MapKeyMove.Pan(0f, MAP_KEY_PAN), mapKeyMove(KeyEvent.KEYCODE_DPAD_DOWN, shift = false))
        assertEquals(MapKeyMove.Rotate(MAP_KEY_ROTATE), mapKeyMove(KeyEvent.KEYCODE_DPAD_RIGHT, shift = true))
        assertEquals(MapKeyMove.Tilt(MAP_KEY_TILT), mapKeyMove(KeyEvent.KEYCODE_DPAD_UP, shift = true))
    }

    @Test fun leavesOtherKeysAndChordsAlone() {
        assertNull(mapKeyMove(KeyEvent.KEYCODE_A, shift = false))
        assertNull(mapKeyMove(KeyEvent.KEYCODE_DPAD_LEFT, shift = false, alt = true))
        assertNull(mapKeyMove(KeyEvent.KEYCODE_DPAD_UP, shift = false, ctrl = true))
    }
}
