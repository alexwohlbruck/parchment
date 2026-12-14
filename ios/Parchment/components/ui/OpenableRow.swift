import SwiftUI

/// A list row whose content opens its page, with its switches and ⋯ menu beside that button rather than inside it. A
/// button's label reads as one element, so a menu inside it turned the whole row into the menu for VoiceOver, Voice
/// Control and Full Keyboard Access.
struct OpenableRow<Content: View, Trailing: View>: View {
    var open: (() -> Void)?
    @ViewBuilder let content: Content
    @ViewBuilder let trailing: Trailing

    var body: some View {
        HStack(spacing: 12) {
            if let open {
                Button(action: open) { leading }.buttonStyle(.plain)
            } else {
                leading
            }
            trailing
        }
        .frame(minHeight: 44)
        .contentShape(.rect)
    }

    private var leading: some View {
        content.frame(maxWidth: .infinity, alignment: .leading).contentShape(.rect)
    }
}
