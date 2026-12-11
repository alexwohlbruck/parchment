import ParchmentKit
import SwiftUI

/// `VehicleList.vue`: the Trackers tab, located vehicles first, then those with no location under their own header.
struct TrackerList: View {
    @Environment(Router.self) private var router
    private let store = VehiclesStore.shared

    var body: some View {
        if let picking = store.picking { VehiclePickBanner(vehicle: picking) }
        if store.vehicles.isEmpty, !store.isLoading {
            Section {
                ContentUnavailableView {
                    Label("lookout.tabs.trackers", systemImage: "mappin").labelStyle(.iconOnly)
                } description: {
                    Text("lookout.trackers.empty")
                } actions: {
                    Button("lookout.trackers.addVehicles", systemImage: "gearshape") { router.push(.navigationSettings(section: "vehicles")) }
                        .buttonStyle(.borderedProminent)
                }
            }
            .listRowBackground(Color.clear)
        } else {
            let located = store.vehicles.filter { $0.lastKnownLocation != nil }
            let unlocated = store.vehicles.filter { $0.lastKnownLocation == nil }
            if !located.isEmpty {
                Section { ForEach(located) { TrackerRow(vehicle: $0) } }
            }
            if !unlocated.isEmpty {
                Section {
                    ForEach(unlocated) { TrackerRow(vehicle: $0) }
                } header: {
                    if !located.isEmpty { Text("lookout.trackers.noLocation") }
                }
            }
        }
    }
}

/// `VehicleListRow.vue`.
private struct TrackerRow: View {
    let vehicle: UserVehicle

    var body: some View {
        NavigationLink(value: AppRoute.trackerDetail(id: vehicle.id)) {
            HStack(spacing: 12) {
                VehicleDisc(vehicle: vehicle, size: 40, filled: vehicle.lastKnownLocation != nil)
                VStack(alignment: .leading, spacing: 1) {
                    Text(verbatim: Vehicles.displayName(vehicle))
                        .foregroundStyle(vehicle.lastKnownLocation == nil ? .secondary : .primary)
                    if vehicle.lastKnownLocation != nil {
                        Text(verbatim: VehicleText.typeLine(vehicle)).font(.footnote).foregroundStyle(.secondary)
                        FreshnessLine(stale: !Vehicles.staleness(vehicle).isRecent, text: Vehicles.locationLabel(vehicle))
                    } else {
                        Label("lookout.trackers.noLocationSet", systemImage: "mappin.slash")
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            }
        }
        .contextMenu { VehicleActions(vehicle: vehicle, showOnMap: true) }
    }
}

/// The type, and the fuel when there is one.
enum VehicleText {
    static func typeLine(_ vehicle: UserVehicle) -> String {
        let type = Vehicles.typeLabel(vehicle.type)
        guard let energy = vehicle.energyType else { return type }
        return "\(type) · \(t("settings.vehicles.energyTypes.\(energy)"))"
    }
}

/// A round plate with the vehicle's glyph: filled when located (or fresh), muted otherwise.
struct VehicleDisc: View {
    let vehicle: UserVehicle
    var size: CGFloat = 40
    var filled = true

    var body: some View {
        LucideGlyph(name: Vehicles.icon(vehicle.type), size: size * 0.45)
            .foregroundStyle(filled ? Color(.systemBackground) : .secondary)
            .frame(width: size, height: size)
            .background(filled ? AnyShapeStyle(Color.primary) : AnyShapeStyle(.fill.tertiary), in: Circle())
    }
}

/// `VehicleLocationPickerBanner.vue` as a row at the top of the sheet: what the next map tap does, and Cancel.
struct VehiclePickBanner: View {
    let vehicle: UserVehicle

    var body: some View {
        Section {
            HStack(spacing: 10) {
                Image(systemName: "mappin").foregroundStyle(.tint)
                Text(verbatim: t("lookout.trackers.pickPrompt", ["name": Vehicles.displayName(vehicle)]))
                    .font(.subheadline.weight(.medium))
                Spacer(minLength: 8)
                Button("general.cancel", systemImage: "xmark") { VehiclesStore.shared.cancelPick() }
                    .labelStyle(.iconOnly)
                    .buttonStyle(.bordered)
                    .buttonBorderShape(.circle)
            }
        }
    }
}
