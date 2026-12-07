import SwiftUI

/// The rows that replace the results while a stop is being typed, as Maps does: Current location first, then the
/// server's suggestions.
struct WaypointSuggestions: View {
    let model: WaypointSuggestionsModel
    let offersCurrentLocation: Bool
    let onCurrentLocation: () -> Void
    let onPick: (AutocompleteResult) -> Void

    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        let currentLocation = offersCurrentLocation && model.showsCurrentLocation(label: String(localized: "directions.currentLocation"))
        VStack(spacing: 0) {
            if currentLocation {
                row(icon: ItemIcon(systemImage: "location.fill", color: .cobalt, size: .sm, variant: .solid),
                    title: Text("directions.currentLocation"), subtitle: Text("directions.useCurrentLocation"),
                    action: onCurrentLocation)
            }
            ForEach(model.results) { result in
                row(icon: ItemIcon(SearchSuggestions.iconName(result),
                                   iconPack: result.iconPack == IconPack.maki.rawValue ? .maki : .lucide,
                                   size: .sm, variant: .solid,
                                   customColor: CategoryPaletteStore.shared.color(SearchSuggestions.iconCategory(result), dark: colorScheme == .dark),
                                   shape: .circle),
                    title: Text(verbatim: result.title),
                    subtitle: result.description?.nilIfEmpty.map { Text(verbatim: $0) }) { onPick(result) }
            }
            if model.isLoading && model.results.isEmpty {
                ProgressView().frame(maxWidth: .infinity, minHeight: 44)
            } else if !model.query.isEmpty && model.results.isEmpty && !currentLocation {
                Text("directions.noResults")
                    .foregroundStyle(.secondary)
                    .frame(maxWidth: .infinity, minHeight: 44)
            }
        }
        .animation(.smooth, value: model.results.map(\.id))
    }

    private func row(icon: some View, title: Text, subtitle: Text?, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                icon
                VStack(alignment: .leading, spacing: 2) {
                    title.font(.body).foregroundStyle(.primary).lineLimit(1)
                    subtitle?.font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 6)
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .transition(.opacity)
    }
}
