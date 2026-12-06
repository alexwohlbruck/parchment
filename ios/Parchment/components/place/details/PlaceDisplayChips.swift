import SwiftUI

/// The server's amenity chips, as `PlaceDisplayChips.vue`. Diet chips go in Details instead.
struct PlaceDisplayChips: View {
    let place: Place

    var body: some View {
        let chips = place.displayChips.filter { $0.section == nil }
        if !chips.isEmpty {
            FlowLayout(spacing: 6) {
                ForEach(chips, id: \.id) { chip in
                    DisplayChipView(chip: chip)
                }
            }
        }
    }
}

/// One chip: a Lucide glyph and its label in a capsule. A chip with a search opens it.
struct DisplayChipView: View {
    let chip: DisplayChip

    var body: some View {
        if let searchId = chip.searchId {
            Button {
                Router.shared.push(.searchResults(SearchQuery(categoryId: searchId, categoryName: chip.label)))
            } label: { label }
            .buttonStyle(.plain)
        } else {
            label
        }
    }

    private var isNegative: Bool { chip.sentiment == "negative" }

    private var label: some View {
        HStack(spacing: 4) {
            LucideGlyph(name: Self.iconName(chip.icon), size: 12)
            Text(chip.label).font(.system(size: 12))
        }
        .foregroundStyle(isNegative ? .secondary : .primary)
        .padding(.horizontal, 8)
        .padding(.vertical, 3)
        .background(isNegative ? Color.clear : Color(.tertiarySystemFill), in: Capsule())
        .overlay(Capsule().strokeBorder(Color(.separator), lineWidth: 0.5))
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
