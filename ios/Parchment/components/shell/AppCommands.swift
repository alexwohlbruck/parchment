import SwiftUI

/// 24c's shortcuts as menus, so they show in the ⌘-hold overlay and iPadOS's menu bar: Map, Navigation, and raising
/// the card in View.
struct AppCommands: Commands {
    var body: some Commands {
        #if targetEnvironment(macCatalyst)
        // One map window: the router and the map are app-wide, so a second window would only mirror the first.
        CommandGroup(replacing: .newItem) {}
        CommandGroup(replacing: .appSettings) { buttons(Hotkey.items(inMac: .app)) }
        CommandGroup(after: .pasteboard) {
            Divider()
            buttons(Hotkey.items(inMac: .edit))
        }
        CommandGroup(before: .sidebar) { buttons(Hotkey.items(inMac: .view)) }
        CommandMenu("navigation.goMenu") { buttons(Hotkey.items(inMac: .go)) }
        #else
        CommandMenu("navigation.title") { buttons(Hotkey.items(in: .navigation)) }
        CommandMenu("map.title") { buttons(Hotkey.items(in: .map)) }
        CommandGroup(after: .sidebar) { buttons(Hotkey.items(in: .view)) }
        #endif
    }

    private func buttons(_ shortcuts: [Hotkey]) -> some View {
        ForEach(shortcuts, id: \.self) { shortcut in
            if [.gotoDashboard, .zoomIn, .locate].contains(shortcut) { Divider() }
            Button(LocalizedStringKey(label(shortcut))) { HotkeyService.run(shortcut) }
                .keyboardShortcut(shortcut.combo.keyEquivalent, modifiers: shortcut.combo.modifiers.eventModifiers)
                .disabled(!HotkeyService.isEnabled(shortcut))
            if [.directions, .gotoOfflineMaps, .resetNorth].contains(shortcut) { Divider() }
        }
    }

    private func label(_ shortcut: Hotkey) -> String {
        guard shortcut == .toggleCard else { return shortcut.labelKey }
        return CommandStore.shared.isCardRaised ? "general.collapse" : "general.expand"
    }
}

extension Hotkey.Combo {
    var keyEquivalent: KeyEquivalent {
        key == Self.escape ? .escape : KeyEquivalent(Character(key))
    }
}

extension Hotkey.Modifiers {
    var eventModifiers: EventModifiers {
        var modifiers: EventModifiers = []
        if contains(.command) { modifiers.insert(.command) }
        if contains(.shift) { modifiers.insert(.shift) }
        if contains(.option) { modifiers.insert(.option) }
        return modifiers
    }
}

/// The web's `/`, which focuses search. Kept out of the menus since ⌘F is listed there; a text field types it.
struct SlashShortcut: View {
    var body: some View {
        Button("palette.commands.search.name") { HotkeyService.run(.search) }
            .keyboardShortcut("/", modifiers: [])
            .disabled(!HotkeyService.isEnabled(.search))
            .opacity(0)
            .frame(width: 0, height: 0)
            .accessibilityHidden(true)
    }
}
