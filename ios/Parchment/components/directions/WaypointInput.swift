import SwiftUI

/// From and To, as `WaypointInput.vue` in its two-stop form: a grouped card of text fields with a marker each, a
/// connector between them, a `⋯` menu per stop and Swap beside them.
struct WaypointInput: View {
    let waypoints: [Waypoint]
    @Binding var texts: [String]
    /// The stop being typed in, kept by the caller; the field's own focus follows it both ways.
    @Binding var focused: Int?
    let canUseCurrentLocation: Bool
    let onCurrentLocation: (Int) -> Void
    let onClear: (Int) -> Void
    let onSwap: () -> Void
    let onSubmit: () -> Void

    @State private var swapTurns = 0.0
    @FocusState private var focus: Int?
    @Environment(\.colorScheme) private var colorScheme

    private static let markerColumn: CGFloat = 20

    var body: some View {
        HStack(spacing: 4) {
            VStack(spacing: 0) {
                row(0)
                Divider().padding(.leading, Self.markerColumn + 12)
                row(1)
            }
            .overlay(alignment: .leading) { connector }
            swap
        }
        .padding(.leading, 12)
        .padding(.trailing, 4)
        .background(Color(.secondarySystemGroupedBackground), in: .rect(cornerRadius: 12, style: .continuous))
        .onChange(of: focus) { _, focus in if focused != focus { focused = focus } }
        .onChange(of: focused) { _, focused in if focus != focused { focus = focused } }
    }

    private func row(_ index: Int) -> some View {
        let waypoint = waypoints[index]
        let showsChip = Waypoints.isCurrentLocation(waypoint) && texts[index].isEmpty
        return HStack(spacing: 12) {
            marker(waypoint).frame(width: Self.markerColumn)
            ZStack(alignment: .leading) {
                TextField(showsChip ? "" : (index == 0 ? "directions.from" : "directions.to"), text: $texts[index])
                    .focused($focus, equals: index)
                    .submitLabel(.route)
                    .onSubmit(onSubmit)
                    .autocorrectionDisabled()
                if showsChip && focus != index {
                    Label("directions.currentLocation", systemImage: "location.fill")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(.tint)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 4)
                        .background(.tint.opacity(0.12), in: .capsule)
                        .allowsHitTesting(false)
                        .transition(.opacity)
                }
            }
            menu(index, waypoint: waypoint)
        }
        .frame(minHeight: 44)
        .animation(.smooth, value: showsChip)
    }

    private func menu(_ index: Int, waypoint: Waypoint) -> some View {
        Menu {
            if waypoint.point == nil, canUseCurrentLocation {
                Button("directions.currentLocation", systemImage: "location") { onCurrentLocation(index) }
            }
            Button("general.clear", systemImage: "xmark.circle") { onClear(index) }
                .disabled(waypoint.point == nil && texts[index].isEmpty)
        } label: {
            Image(systemName: "ellipsis")
                .foregroundStyle(.secondary)
                .frame(width: 32, height: 44)
                .contentShape(.rect)
        }
        .accessibilityLabel(Text("general.more"))
    }

    /// The stop's place in its category colour, or a hollow ring for Current location and an empty stop.
    @ViewBuilder
    private func marker(_ waypoint: Waypoint) -> some View {
        if let place = waypoint.place, !Waypoints.isCurrentLocation(waypoint) {
            ItemIcon(SearchResults.iconName(place), iconPack: SearchResults.iconPack(place), size: .xs, variant: .solid,
                     customColor: CategoryPaletteStore.shared.color(SearchResults.category(place), dark: colorScheme == .dark),
                     shape: .circle)
        } else {
            Circle()
                .fill(Color(.systemBackground))
                .strokeBorder(.primary.opacity(0.6), lineWidth: 1.5)
                .frame(width: 16, height: 16)
        }
    }

    private var connector: some View {
        Rectangle()
            .fill(.secondary.opacity(0.5))
            .frame(width: 1.5, height: 18)
            .offset(x: Self.markerColumn / 2 - 0.75)
            .accessibilityHidden(true)
    }

    private var swap: some View {
        Button {
            withAnimation(.smooth) { swapTurns += 180 }
            onSwap()
        } label: {
            Image(systemName: "arrow.up.arrow.down")
                .font(.body.weight(.medium))
                .rotationEffect(.degrees(swapTurns))
                .frame(width: 44, height: 44)
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .foregroundStyle(.secondary)
        .accessibilityLabel(Text("directions.swap"))
    }
}
