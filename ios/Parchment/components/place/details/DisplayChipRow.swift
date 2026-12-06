import SwiftUI

/// One of the server's display chips (`PlaceDisplayChips.vue`) as a Details row: its glyph and label. A chip with a
/// search opens it.
struct DisplayChipRow: View {
    let chip: DisplayChip

    var body: some View {
        if let searchId = chip.searchId {
            Button {
                Router.shared.push(.searchResults(SearchQuery(categoryId: searchId, categoryName: chip.label)))
            } label: {
                row.overlay(alignment: .trailing) {
                    Image(systemName: "chevron.right").font(.footnote.weight(.semibold)).foregroundStyle(.tertiary)
                }
            }
            .buttonStyle(.plain)
        } else {
            row
        }
    }

    private var row: some View {
        DetailFactRow(icon: Self.iconName(chip.icon)) {
            Text(chip.label).foregroundStyle(chip.sentiment == "negative" ? .secondary : .primary)
        }
    }

    /// `credit-card` → `CreditCard`; a name the font lacks draws `Info`.
    static func iconName(_ kebab: String) -> String {
        let name = LucideIcon.pascalCase(kebab)
        return LucideIcon.codepoint(name) == nil ? "Info" : name
    }
}

extension DisplayChip {
    var id: String { "\(key)_\(value)" }
}
