package app.parchment.services.system

import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.KeyboardShortcutInfo
import app.parchment.lib.shortcuts.ShortcutAction
import app.parchment.lib.shortcuts.listedShortcuts
import app.parchment.lib.shortcuts.matchShortcut

/** The table's groups as Android's keyboard shortcuts helper (Meta+/) lists them, each row under its first chord. */
fun shortcutGroups(palette: Boolean, translate: (String) -> String): List<KeyboardShortcutGroup> =
    listedShortcuts(palette).map { (group, rows) ->
        KeyboardShortcutGroup(
            translate(group.titleKey),
            rows.map { row -> row.chords.first().let { KeyboardShortcutInfo(translate(row.labelKey), it.keyCode, it.metaState) } },
        )
    }

/** The table's action for this key press, once per press except the zoom keys, which repeat while held. */
fun KeyEvent.shortcutAction(typing: Boolean, immersive: Boolean): ShortcutAction? {
    if (action != KeyEvent.ACTION_DOWN) return null
    val found = matchShortcut(keyCode, isCtrlPressed || isMetaPressed, isShiftPressed, isAltPressed, typing, immersive) ?: return null
    return found.takeIf { repeatCount == 0 || it == ShortcutAction.ZoomIn || it == ShortcutAction.ZoomOut }
}
