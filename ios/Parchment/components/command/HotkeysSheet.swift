import SwiftUI

/// `HotkeysMenu.vue`: every keyboard shortcut with its keys, searchable. The account menu opens it while a keyboard
/// is attached; holding ⌘ shows the same list as the system's overlay.
struct HotkeysSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var query = ""

    var body: some View {
        NavigationStack {
            List {
                ForEach(HotkeysSheet.sections, id: \.title) { section in
                    let rows = HotkeysSheet.filter(section.items, query: query)
                    if !rows.isEmpty {
                        Section(LocalizedStringKey(section.title)) {
                            ForEach(rows, id: \.self) { shortcut in
                                LabeledContent {
                                    Text(verbatim: shortcut.combo.glyphs).monospaced()
                                } label: {
                                    Text(LocalizedStringKey(shortcut.labelKey))
                                }
                            }
                        }
                    }
                }
            }
            .searchable(text: $query, prompt: Text("hotkeys.search"))
            .navigationTitle("palette.commands.openHotkeysMenu.name")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { CloseItem { dismiss() } }
        }
    }

    /// The card toggle's label flips with the card, so it isn't listed.
    static let sections: [(title: String, items: [Hotkey])] = [
        ("navigation.title", Hotkey.items(in: .navigation)),
        ("map.title", Hotkey.items(in: .map)),
    ]

    static func filter(_ items: [Hotkey], query: String) -> [Hotkey] {
        let query = query.trimmingCharacters(in: .whitespaces)
        guard !query.isEmpty else { return items }
        return items.filter { String(localized: String.LocalizationValue($0.labelKey)).localizedStandardContains(query) }
    }
}
