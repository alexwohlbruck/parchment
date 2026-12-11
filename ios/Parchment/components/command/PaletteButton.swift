import SwiftUI

/// The search field's way into the palette where a keyboard makes it useful, as the web's field shows ⌘K.
struct PaletteButton: View {
    var body: some View {
        Button { HotkeyService.run(.palette) } label: {
            Image(systemName: "command")
                .font(.subheadline)
                .foregroundStyle(.secondary)
                .frame(minWidth: 28, minHeight: 28)
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .hoverEffect(.highlight)
        .accessibilityLabel(Text("palette.commands.openPalette.name"))
        .help(Text("palette.commands.openPalette.name"))
    }
}
