import SwiftUI

/// The stops, as `WaypointInput.vue`: a grouped card of text fields with a marker each and a connector between them, a
/// `⋯` menu per stop, Swap between each pair, the leg row under each stop a multi-stop trip reaches, and Add Stop as the
/// card's last row, as Maps lists it. A stop's marker drags it to another place in the order.
struct WaypointInput: View {
    let waypoints: [Waypoint]
    @Binding var texts: [String]
    /// The stop being typed in, kept by the caller; the field's own focus follows it both ways.
    @Binding var focused: Int?
    let canUseCurrentLocation: Bool
    /// Under each stop, the leg arriving at it while the trip is planned leg by leg.
    var legRows: [LegRow?] = []
    var activeLeg = 0
    let onCurrentLocation: (Int) -> Void
    let onClear: (Int) -> Void
    let onSwap: (Int) -> Void
    var onMove: (Int, Int) -> Void = { _, _ in }
    var onTime: ((Int) -> Void)?
    /// Whether the trip already has a departure, which is the origin's time.
    var hasDeparture = false
    var onAddStop: (() -> Void)?
    var onLeg: (Int) -> Void = { _ in }
    let onSubmit: () -> Void

    @State private var swapTurns: [Int: Double] = [:]
    @State private var dropTarget: Int?
    @FocusState private var focus: Int?
    @Environment(\.colorScheme) private var colorScheme

    private static let markerColumn: CGFloat = 20
    private static let swapColumn: CGFloat = 44
    private static let rowHeight: CGFloat = 44

    struct LegRow: Equatable {
        var index: Int
        var status: String
        var chips: [TripChip]
    }

    var body: some View {
        VStack(spacing: 0) {
            ForEach(waypoints.indices, id: \.self) { index in
                if index > 0 { divider(after: index - 1) }
                row(index)
                if index < legRows.count, let leg = legRows[index] { legRow(leg) }
            }
            if let onAddStop {
                Divider().padding(.leading, Self.markerColumn + 24)
                addStop(onAddStop)
            }
        }
        .padding(.leading, 12)
        .cardBackground(in: .rect(cornerRadius: 12, style: .continuous), onGlass: .none)
        .clipShape(.rect(cornerRadius: 12, style: .continuous))
        .onChange(of: focus) { _, focus in if focused != focus { focused = focus } }
        .onChange(of: focused) { _, focused in if focus != focused { focus = focused } }
    }

    // MARK: Rows

    /// The caller syncs `texts` after `waypoints` changes, so a stop added from outside renders once before its text.
    private func text(_ index: Int) -> String {
        texts.indices.contains(index) ? texts[index] : ""
    }

    private func textBinding(_ index: Int) -> Binding<String> {
        Binding(get: { text(index) }, set: { if texts.indices.contains(index) { texts[index] = $0 } })
    }

    private func row(_ index: Int) -> some View {
        let waypoint = waypoints[index]
        let showsChip = Waypoints.isCurrentLocation(waypoint) && text(index).isEmpty
        return HStack(spacing: 12) {
            marker(waypoint, index: index)
                .frame(width: Self.markerColumn, height: Self.rowHeight)
                .contentShape(.rect)
                .draggable(String(index)) { marker(waypoint, index: index) }
                .accessibilityHidden(true)
            ZStack(alignment: .leading) {
                TextField(showsChip ? "" : (index == 0 ? "directions.from" : "directions.to"), text: textBinding(index))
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
            Color.clear.frame(width: Self.swapColumn - 4)
        }
        .frame(minHeight: Self.rowHeight)
        .accessibilityElement(children: .contain)
        .accessibilityActions {
            if index > 0 { Button("general.moveUp") { onMove(index, index - 1) } }
            if index < waypoints.count - 1 { Button("general.moveDown") { onMove(index, index + 1) } }
        }
        .background(alignment: .top) {
            if dropTarget == index { Rectangle().fill(Theme.primary).frame(height: 2) }
        }
        .dropDestination(for: String.self) { items, _ in
            guard let from = items.first.flatMap(Int.init), from != index else { return false }
            onMove(from, index)
            return true
        } isTargeted: { dropTarget = $0 ? index : (dropTarget == index ? nil : dropTarget) }
        .animation(.smooth, value: showsChip)
    }

    private func menu(_ index: Int, waypoint: Waypoint) -> some View {
        Menu {
            if let onTime, waypoint.point != nil || waypoint.timeConstraint != nil {
                let hasTime = index == 0 ? hasDeparture : waypoint.timeConstraint != nil
                Button(hasTime ? "directions.waypointTime.editTime" : "directions.waypointTime.setTime", systemImage: "clock") {
                    onTime(index)
                }
            }
            if text(index).isEmpty, waypoint.point == nil || !Waypoints.isCurrentLocation(waypoint), canUseCurrentLocation {
                Button("directions.currentLocation", systemImage: "location") { onCurrentLocation(index) }
            }
            Divider()
            Button("general.clear", systemImage: waypoints.count > 2 ? "minus.circle" : "xmark.circle") { onClear(index) }
                .disabled(waypoints.count <= 2 && waypoint.point == nil && text(index).isEmpty)
        } label: {
            Image(systemName: "ellipsis")
                .foregroundStyle(.secondary)
                .frame(width: 32, height: Self.rowHeight)
                .contentShape(.rect)
        }
        .accessibilityLabel(Text("general.more"))
    }

    /// The leg arriving at a stop: its chips and times, or what it's waiting for. The active one is marked.
    private func legRow(_ leg: LegRow) -> some View {
        let active = leg.index == activeLeg
        return Button { onLeg(leg.index) } label: {
            HStack(spacing: 8) {
                if !leg.chips.isEmpty { TripLegChips(chips: leg.chips).frame(maxWidth: .infinity, alignment: .leading) }
                Text(verbatim: leg.status)
                    .font(.footnote.weight(active ? .medium : .regular))
                    .monospacedDigit()
                    .foregroundStyle(active ? .primary : .secondary)
                    .frame(maxWidth: leg.chips.isEmpty ? .infinity : nil, alignment: .leading)
                    .lineLimit(1)
            }
            .padding(.leading, Self.markerColumn + 24)
            .padding(.trailing, Self.swapColumn)
            .frame(height: 32)
            .background(active ? Theme.primary.opacity(0.1) : .clear)
            .overlay(alignment: .leading) {
                if active { Capsule().fill(Theme.primary).frame(width: 2).padding(.vertical, 6) }
            }
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .padding(.leading, -12)
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private func divider(after index: Int) -> some View {
        ZStack(alignment: .trailing) {
            Divider().padding(.leading, Self.markerColumn + 12).padding(.trailing, Self.swapColumn)
            swap(index)
        }
        .frame(height: 0)
        .overlay(alignment: .leading) { connector }
        .zIndex(1)
    }

    private func addStop(_ action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: "plus")
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(.white)
                    .frame(width: 18, height: 18)
                    .background(Theme.primary, in: .circle)
                    .frame(width: Self.markerColumn)
                Text("directions.addStop").foregroundStyle(Theme.primary)
                Spacer(minLength: 0)
            }
            .frame(minHeight: Self.rowHeight)
            .contentShape(.rect)
        }
        .buttonStyle(.plain)
    }

    /// The stop's place in its category colour, or a hollow ring for Current location and an empty stop.
    @ViewBuilder
    private func marker(_ waypoint: Waypoint, index: Int) -> some View {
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

    private func swap(_ index: Int) -> some View {
        Button {
            withAnimation(.smooth) { swapTurns[index, default: 0] += 180 }
            onSwap(index)
        } label: {
            Image(systemName: "arrow.up.arrow.down")
                .font(.body.weight(.medium))
                .rotationEffect(.degrees(swapTurns[index, default: 0]))
                .frame(width: Self.swapColumn, height: Self.swapColumn)
                .contentShape(.rect)
        }
        .buttonStyle(.plain)
        .foregroundStyle(.secondary)
        .accessibilityLabel(Text("directions.swap"))
    }
}
