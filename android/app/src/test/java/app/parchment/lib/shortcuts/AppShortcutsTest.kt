package app.parchment.lib.shortcuts

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppShortcutsTest {
    private fun match(key: Int, ctrl: Boolean = false, shift: Boolean = false, alt: Boolean = false, typing: Boolean = false, immersive: Boolean = false) =
        matchShortcut(key, ctrl, shift, alt, typing, immersive)

    @Test fun mapsTheSpecsChords() {
        assertEquals(ShortcutAction.FocusSearch, match(KeyEvent.KEYCODE_F, ctrl = true))
        assertEquals(ShortcutAction.FocusSearch, match(KeyEvent.KEYCODE_SLASH))
        assertEquals(ShortcutAction.CommandPalette, match(KeyEvent.KEYCODE_K, ctrl = true))
        assertEquals(ShortcutAction.OpenSettings, match(KeyEvent.KEYCODE_COMMA, ctrl = true))
        assertEquals(ShortcutAction.ToggleCard, match(KeyEvent.KEYCODE_S, ctrl = true, alt = true))
        assertEquals(ShortcutAction.Directions, match(KeyEvent.KEYCODE_D, ctrl = true))
        assertEquals(ShortcutAction.Layers, match(KeyEvent.KEYCODE_L, ctrl = true, shift = true))
        assertEquals(ShortcutAction.Locate, match(KeyEvent.KEYCODE_L, ctrl = true))
        assertEquals(ShortcutAction.ResetNorth, match(KeyEvent.KEYCODE_N, ctrl = true, shift = true))
        assertEquals(ShortcutAction.ZoomIn, match(KeyEvent.KEYCODE_EQUALS, ctrl = true))
        assertEquals(ShortcutAction.ZoomIn, match(KeyEvent.KEYCODE_NUMPAD_ADD, ctrl = true))
        assertEquals(ShortcutAction.ZoomOut, match(KeyEvent.KEYCODE_MINUS, ctrl = true))
        assertEquals(ShortcutAction.Back, match(KeyEvent.KEYCODE_DPAD_LEFT, alt = true))
    }

    @Test fun goesToPagesInTheRailsOrder() {
        val pages = (KeyEvent.KEYCODE_1..KeyEvent.KEYCODE_6).map { match(it, ctrl = true) }
        assertEquals(
            listOf(
                ShortcutAction.GoToDashboard, ShortcutAction.GoToDirections, ShortcutAction.GoToLibrary,
                ShortcutAction.GoToLookout, ShortcutAction.GoToTimeline, ShortcutAction.GoToOfflineMaps,
            ),
            pages,
        )
        assertNull(match(KeyEvent.KEYCODE_7, ctrl = true))
    }

    @Test fun modifiersMustMatchExactly() {
        assertNull(match(KeyEvent.KEYCODE_D))
        assertNull(match(KeyEvent.KEYCODE_K, ctrl = true, shift = true))
        assertNull(match(KeyEvent.KEYCODE_SLASH, shift = true))
    }

    @Test fun aTypedCharacterStaysInTheFieldButChordsStillFire() {
        assertNull(match(KeyEvent.KEYCODE_SLASH, typing = true))
        assertEquals(ShortcutAction.FocusSearch, match(KeyEvent.KEYCODE_F, ctrl = true, typing = true))
        assertEquals(ShortcutAction.Back, match(KeyEvent.KEYCODE_DPAD_LEFT, alt = true, typing = true))
    }

    @Test fun escapeIsLeftToTheSystemsBack() {
        assertNull(match(KeyEvent.KEYCODE_ESCAPE))
    }

    @Test fun immersiveRoutesTakeNoShortcuts() {
        assertNull(match(KeyEvent.KEYCODE_K, ctrl = true, immersive = true))
        assertNull(match(KeyEvent.KEYCODE_EQUALS, ctrl = true, immersive = true))
    }

    @Test fun everyChordIsUnique() {
        val chords = APP_SHORTCUTS.flatMap { it.chords }
        assertEquals(chords.size, chords.toSet().size)
    }

    @Test fun helperListsMapAndNavigationWithoutEscOrAPaletteItLacks() {
        val withPalette = listedShortcuts(palette = true)
        assertEquals(listOf(ShortcutGroup.Map, ShortcutGroup.Navigation), withPalette.keys.toList())
        assertTrue(withPalette.getValue(ShortcutGroup.Navigation).any { it.action == ShortcutAction.CommandPalette })
        assertFalse(withPalette.values.flatten().any { it.action == ShortcutAction.Close })
        assertFalse(listedShortcuts(palette = false).values.flatten().any { it.action == ShortcutAction.CommandPalette })
    }

    @Test fun keycapsReadInAndroidsOrder() {
        assertEquals(listOf("Ctrl", "Alt", "S"), keycaps(KeyChord(KeyEvent.KEYCODE_S, ctrl = true, alt = true)))
        assertEquals(listOf("Ctrl", "Shift", "L"), keycaps(KeyChord(KeyEvent.KEYCODE_L, ctrl = true, shift = true)))
        assertEquals(listOf("Ctrl", "K"), keycaps(chordFor(ShortcutAction.CommandPalette)!!))
        assertEquals(listOf("Ctrl", "="), keycaps(chordFor(ShortcutAction.ZoomIn)!!))
        assertEquals(KeyEvent.META_CTRL_ON or KeyEvent.META_SHIFT_ON, KeyChord(KeyEvent.KEYCODE_N, ctrl = true, shift = true).metaState)
    }
}
