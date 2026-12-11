package app.parchment.lib.shortcuts

import android.view.KeyEvent

/** The keyboard shortcuts helper's groups, titled by their web keys. */
enum class ShortcutGroup(val titleKey: String) {
    Map("map.title"),
    Navigation("navigation.title"),
}

/** What a shortcut does. The shell decides how; the table only says which keys ask for it. */
enum class ShortcutAction {
    FocusSearch, CommandPalette, OpenSettings, ToggleCard, ToggleSidebar, Directions, Layers,
    ZoomIn, ZoomOut, Locate, ResetNorth,
    GoToDashboard, GoToDirections, GoToLibrary, GoToLookout, GoToTimeline, GoToOfflineMaps,
    Back, Close,
}

/** One key with its modifiers. Ctrl stands for Meta too, which ChromeOS and desktop keyboards send for the same keys. */
data class KeyChord(val keyCode: Int, val ctrl: Boolean = false, val shift: Boolean = false, val alt: Boolean = false) {
    /** `KeyEvent.META_*` flags, as `KeyboardShortcutInfo` takes them. */
    val metaState: Int
        get() = (if (ctrl) KeyEvent.META_CTRL_ON else 0) or (if (shift) KeyEvent.META_SHIFT_ON else 0) or (if (alt) KeyEvent.META_ALT_ON else 0)
}

/**
 * A row of 24c's table: [chords] all run [action]; the first is the one the helper lists. [listed] false keeps a row out
 * of the helper when the system handles it (Esc).
 */
data class AppShortcut(
    val action: ShortcutAction,
    val chords: List<KeyChord>,
    val group: ShortcutGroup,
    val labelKey: String,
    val listed: Boolean = true,
)

private fun ctrl(keyCode: Int, shift: Boolean = false, alt: Boolean = false) = KeyChord(keyCode, ctrl = true, shift = shift, alt = alt)

/** 24c's shortcut table: the helper, the handlers and the palette's key hints all read it. */
val APP_SHORTCUTS: List<AppShortcut> = listOf(
    AppShortcut(ShortcutAction.ZoomIn, listOf(ctrl(KeyEvent.KEYCODE_EQUALS), ctrl(KeyEvent.KEYCODE_PLUS), ctrl(KeyEvent.KEYCODE_NUMPAD_ADD)), ShortcutGroup.Map, "map.controls.zoomIn"),
    AppShortcut(ShortcutAction.ZoomOut, listOf(ctrl(KeyEvent.KEYCODE_MINUS), ctrl(KeyEvent.KEYCODE_NUMPAD_SUBTRACT)), ShortcutGroup.Map, "map.controls.zoomOut"),
    AppShortcut(ShortcutAction.Locate, listOf(ctrl(KeyEvent.KEYCODE_L)), ShortcutGroup.Map, "map.controls.locate"),
    AppShortcut(ShortcutAction.ResetNorth, listOf(ctrl(KeyEvent.KEYCODE_N, shift = true)), ShortcutGroup.Map, "map.controls.resetNorth"),
    AppShortcut(ShortcutAction.Layers, listOf(ctrl(KeyEvent.KEYCODE_L, shift = true)), ShortcutGroup.Map, "layers.title"),
    AppShortcut(ShortcutAction.FocusSearch, listOf(ctrl(KeyEvent.KEYCODE_F), KeyChord(KeyEvent.KEYCODE_SLASH)), ShortcutGroup.Navigation, "palette.commands.search.name"),
    AppShortcut(ShortcutAction.CommandPalette, listOf(ctrl(KeyEvent.KEYCODE_K)), ShortcutGroup.Navigation, "palette.commands.openPalette.name"),
    AppShortcut(ShortcutAction.Directions, listOf(ctrl(KeyEvent.KEYCODE_D)), ShortcutGroup.Navigation, "directions.title"),
    AppShortcut(ShortcutAction.OpenSettings, listOf(ctrl(KeyEvent.KEYCODE_COMMA)), ShortcutGroup.Navigation, "settings.title"),
    AppShortcut(ShortcutAction.ToggleCard, listOf(ctrl(KeyEvent.KEYCODE_S, alt = true)), ShortcutGroup.Navigation, "general.expand"),
    AppShortcut(ShortcutAction.ToggleSidebar, listOf(ctrl(KeyEvent.KEYCODE_S, shift = true)), ShortcutGroup.Navigation, "navigation.toggle"),
    AppShortcut(ShortcutAction.GoToDashboard, listOf(ctrl(KeyEvent.KEYCODE_1)), ShortcutGroup.Navigation, "palette.commands.goto.pages.dashboard"),
    AppShortcut(ShortcutAction.GoToDirections, listOf(ctrl(KeyEvent.KEYCODE_2)), ShortcutGroup.Navigation, "palette.commands.goto.pages.directions"),
    AppShortcut(ShortcutAction.GoToLibrary, listOf(ctrl(KeyEvent.KEYCODE_3)), ShortcutGroup.Navigation, "library.title"),
    AppShortcut(ShortcutAction.GoToLookout, listOf(ctrl(KeyEvent.KEYCODE_4)), ShortcutGroup.Navigation, "palette.commands.goto.pages.lookout"),
    AppShortcut(ShortcutAction.GoToTimeline, listOf(ctrl(KeyEvent.KEYCODE_5)), ShortcutGroup.Navigation, "palette.commands.goto.pages.timeline"),
    AppShortcut(ShortcutAction.GoToOfflineMaps, listOf(ctrl(KeyEvent.KEYCODE_6)), ShortcutGroup.Navigation, "offlineMaps.title"),
    AppShortcut(ShortcutAction.Back, listOf(KeyChord(KeyEvent.KEYCODE_DPAD_LEFT, alt = true)), ShortcutGroup.Navigation, "general.back"),
    // The system turns an unhandled Esc into back, so every sheet, page and dialog already closes on it.
    AppShortcut(ShortcutAction.Close, listOf(KeyChord(KeyEvent.KEYCODE_ESCAPE)), ShortcutGroup.Navigation, "general.close", listed = false),
)

/** Actions that still run in immersive routes such as guidance: none but closing. */
private val IMMERSIVE_ACTIONS = setOf(ShortcutAction.Close)

/**
 * The action a key press asks for, or null. A key that types a character (`/`) never fires while a text field has
 * focus; Ctrl and Alt chords do, as the web's `allowInInput` lets view keys through. Esc isn't matched: the system's
 * back fallback handles it. [immersive] leaves only closing.
 */
fun matchShortcut(
    keyCode: Int,
    ctrl: Boolean,
    shift: Boolean,
    alt: Boolean,
    typing: Boolean,
    immersive: Boolean = false,
    shortcuts: List<AppShortcut> = APP_SHORTCUTS,
): ShortcutAction? {
    if (keyCode == KeyEvent.KEYCODE_ESCAPE) return null
    if (typing && !ctrl && !alt) return null
    val action = shortcuts.firstOrNull { shortcut ->
        shortcut.chords.any { it.keyCode == keyCode && it.ctrl == ctrl && it.shift == shift && it.alt == alt }
    }?.action ?: return null
    return action.takeIf { !immersive || it in IMMERSIVE_ACTIONS }
}

/** The shortcut that runs [action], as its first chord, for a key hint beside a palette row. */
fun chordFor(action: ShortcutAction, shortcuts: List<AppShortcut> = APP_SHORTCUTS): KeyChord? =
    shortcuts.firstOrNull { it.action == action }?.chords?.firstOrNull()

/** The keycaps a chord shows, in Android's order: Ctrl, Alt, Shift, then the key. */
fun keycaps(chord: KeyChord): List<String> = buildList {
    if (chord.ctrl) add("Ctrl")
    if (chord.alt) add("Alt")
    if (chord.shift) add("Shift")
    add(keyLabel(chord.keyCode))
}

private fun keyLabel(keyCode: Int): String = when (keyCode) {
    KeyEvent.KEYCODE_EQUALS -> "="
    KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> "+"
    KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> "−"
    KeyEvent.KEYCODE_SLASH -> "/"
    KeyEvent.KEYCODE_COMMA -> ","
    KeyEvent.KEYCODE_DPAD_LEFT -> "←"
    KeyEvent.KEYCODE_ESCAPE -> "Esc"
    in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> (keyCode - KeyEvent.KEYCODE_0).toString()
    in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> ('A' + (keyCode - KeyEvent.KEYCODE_A)).toString()
    else -> keyCode.toString()
}

/** The helper's rows by group, in the table's order; without a palette, Ctrl+K isn't listed. */
fun listedShortcuts(palette: Boolean, shortcuts: List<AppShortcut> = APP_SHORTCUTS): Map<ShortcutGroup, List<AppShortcut>> =
    shortcuts.filter { it.listed && (palette || it.action != ShortcutAction.CommandPalette) }.groupBy { it.group }
