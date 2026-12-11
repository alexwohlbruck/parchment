package app.parchment.lib.map

import android.view.KeyEvent

/** What an arrow key does to the focused map, as MapLibre GL's keyboard handler on the web. */
sealed interface MapKeyMove {
    /** A fraction of the visible map: [dx] east, [dy] south. */
    data class Pan(val dx: Float, val dy: Float) : MapKeyMove

    /** Degrees clockwise. */
    data class Rotate(val degrees: Double) : MapKeyMove

    /** Degrees of pitch added. */
    data class Tilt(val degrees: Double) : MapKeyMove
}

const val MAP_KEY_PAN = 0.1f
const val MAP_KEY_ROTATE = 15.0
const val MAP_KEY_TILT = 10.0

/** Arrows pan; Shift with left and right rotates, with up and down tilts. Any other key, or Ctrl or Alt held, is null. */
fun mapKeyMove(keyCode: Int, shift: Boolean, ctrl: Boolean = false, alt: Boolean = false): MapKeyMove? {
    if (ctrl || alt) return null
    return when (keyCode) {
        KeyEvent.KEYCODE_DPAD_LEFT -> if (shift) MapKeyMove.Rotate(-MAP_KEY_ROTATE) else MapKeyMove.Pan(-MAP_KEY_PAN, 0f)
        KeyEvent.KEYCODE_DPAD_RIGHT -> if (shift) MapKeyMove.Rotate(MAP_KEY_ROTATE) else MapKeyMove.Pan(MAP_KEY_PAN, 0f)
        KeyEvent.KEYCODE_DPAD_UP -> if (shift) MapKeyMove.Tilt(MAP_KEY_TILT) else MapKeyMove.Pan(0f, -MAP_KEY_PAN)
        KeyEvent.KEYCODE_DPAD_DOWN -> if (shift) MapKeyMove.Tilt(-MAP_KEY_TILT) else MapKeyMove.Pan(0f, MAP_KEY_PAN)
        else -> null
    }
}
