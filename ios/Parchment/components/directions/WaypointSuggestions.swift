import ParchmentKit
import SwiftUI

/// The rows that replace the results while a stop is being typed, as Maps does: Current location first, then the
/// server's suggestions, each big place with its arrival points indented under it. An untouched destination lists its
/// own place and points instead.
struct WaypointSuggestions: View {
    struct Destination {
        var parent: Place
        var points: [Place]
        var selectedId: String?
    }

    let model: WaypointSuggestionsModel
    let offersCurrentLocation: Bool
    var destination: Destination?
    let onCurrentLocation: () -> Void
    let onPick: (AutocompleteResult) -> Void
    var onPickPlace: (Place) -> Void = { _ in }
    var onContact: (() -> Void)?

    @State private var expanded: Set<String> = []
    @Environment(\.colorScheme) private var colorScheme

    var body: some View {
        if let destination {
            destinationRows(destination)
        } else {
            suggestions
        }
    }

    private func destinationRows(_ destination: Destination) -> some View {
        let selectedPastFold = destination.points.dropFirst(ArrivalPoints.shownBeforeMore).contains { $0.id == destination.selectedId }
        return VStack(spacing: 0) {
            placeRow(destination.parent, selected: destination.selectedId == destination.parent.id, indented: false)
            pointRows(destination.points, parentId: destination.parent.id, selectedId: destination.selectedId, forceExpanded: selectedPastFold)
        }
    }

    @ViewBuilder
    private func pointRows(_ points: [Place], parentId: String, selectedId: String? = nil, forceExpanded: Bool = false) -> some View {
        let visible = ArrivalPoints.visible(points, expanded: forceExpanded || expanded.contains(parentId))
        ForEach(visible.shown, id: \.id) { point in
            placeRow(point, selected: point.id == selectedId, indented: true)
        }
        if visible.hidden > 0 {
            Button { withAnimation(.smooth) { _ = expanded.insert(parentId) } } label: {
                Text(verbatim: t("directions.moreArrivalPoints", ["count": visible.hidden]))
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
                    .padding(.leading, 16 + 40)
                    .frame(maxWidth: .infinity, minHeight: 36, alignment: .leading)
                    .contentShape(.rect)
            }
            .buttonStyle(.plain)
        }
    }

    private func placeRow(_ place: Place, selected: Bool, indented: Bool) -> some View {
        Button { onPickPlace(place) } label: {
            HStack(spacing: 12) {
                ItemIcon(SearchResults.iconName(place), iconPack: SearchResults.iconPack(place), size: indented ? .xs : .sm, variant: .solid,
                         customColor: CategoryPaletteStore.shared.color(SearchResults.category(place), dark: colorScheme == .dark),
                         shape: .circle)
                Text(verbatim: SearchResults.name(place))
                    .font(indented ? .subheadline : .body)
                    .foregroundStyle(.primary)
                    .lineLimit(1)
                Spacer(minLength: 0)
                if selected { Image(systemName: "checkmark").font(.body.weight(.semibold)).foregroundStyle(.tint) }
            }
            .padding(.leading, indented ? 16 + 40 : 16)
            .padding(.trailing, 16)
            .frame(minHeight: 44)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    private var suggestions: some View {
        let currentLocation = offersCurrentLocation && model.showsCurrentLocation(label: String(localized: "directions.currentLocation"))
        return VStack(spacing: 0) {
            if currentLocation {
                row(icon: ItemIcon(systemImage: "location.fill", color: .cobalt, size: .sm, variant: .solid),
                    title: Text("directions.currentLocation"), subtitle: Text("directions.useCurrentLocation"),
                    action: onCurrentLocation)
            }
            if model.query.isEmpty, let onContact {
                row(icon: ItemIcon(systemImage: "person.crop.circle.fill", color: .iris, size: .sm, variant: .solid),
                    title: Text("platform.contacts.choose"), subtitle: nil, action: onContact)
            }
            ForEach(model.results) { result in
                row(icon: ItemIcon(SearchSuggestions.iconName(result),
                                   iconPack: result.iconPack == IconPack.maki.rawValue ? .maki : .lucide,
                                   size: .sm, variant: .solid,
                                   customColor: CategoryPaletteStore.shared.color(SearchSuggestions.iconCategory(result), dark: colorScheme == .dark),
                                   shape: .circle),
                    title: Text(verbatim: result.title),
                    subtitle: result.description?.nilIfEmpty.map { Text(verbatim: $0) }) { onPick(result) }
                pointRows(model.arrivals.points(for: result.id, mode: model.mode), parentId: result.id)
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
