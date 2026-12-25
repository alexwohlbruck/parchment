import ParchmentKit
import SwiftUI

/// `VehicleDetail.vue`, as Find My's item card: where the vehicle was left, how long ago, and the way there.
struct VehicleDetailView: View {
    @Environment(DirectionsStore.self) private var directions
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router
    let route: AppRoute

    @State private var flown = false

    private let store = VehiclesStore.shared

    private var id: String {
        if case .trackerDetail(let id) = route { return id }
        return ""
    }

    private var vehicle: UserVehicle? { store.vehicle(id) }

    var body: some View {
        Group {
            if let vehicle {
                content(vehicle)
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .pageBar(title: Text(verbatim: vehicle.map(Vehicles.displayName) ?? ""))
        .navigationBarTitleDisplayMode(.inline)
        .task(id: id) {
            if !store.hasLoaded { await store.refresh() }
            guard let vehicle else { return router.replace(with: .lookout) }
            if !flown, let point = vehicle.lastKnownLocation { map.frame(.fly(point, zoom: 15)) }
            flown = true
        }
        .onDisappear { if store.picking?.id == id { store.cancelPick() } }
    }

    private func content(_ vehicle: UserVehicle) -> some View {
        let staleness = Vehicles.staleness(vehicle)
        return List {
            Group {
                if store.picking?.id == vehicle.id { VehiclePickBanner(vehicle: vehicle) }
                Section {
                    VStack(spacing: 6) {
                        VehicleDisc(vehicle: vehicle, size: 80, filled: staleness.isRecent)
                        Text(verbatim: Vehicles.displayName(vehicle)).font(.title2.bold())
                        if vehicle.name?.nilIfEmpty != nil {
                            Text(verbatim: Vehicles.typeLabel(vehicle.type)).font(.subheadline).foregroundStyle(.secondary)
                        }
                        status(vehicle, staleness)
                        HStack(spacing: 10) {
                            Button { directions(vehicle) } label: {
                                Label("directions.title", systemImage: "arrow.triangle.turn.up.right.diamond").lineLimit(1).frame(maxWidth: .infinity)
                            }
                            .actionButton(.primary)
                            .disabled(vehicle.lastKnownLocation == nil)
                            Button { VehiclePick.start(vehicle) } label: {
                                Label("lookout.trackers.setLocation", systemImage: "scope").lineLimit(1).frame(maxWidth: .infinity)
                            }
                            .actionButton()
                        }
                        .controlSize(.large)
                        .padding(.top, 10)
                    }
                    .frame(maxWidth: .infinity)
                }
                .listRowBackground(Color.clear)
                Section {
                    LabeledContent("general.type", value: Vehicles.typeLabel(vehicle.type))
                    if let energy = vehicle.energyType {
                        LabeledContent("lookout.trackers.fuel") { Text(verbatim: t("settings.vehicles.energyTypes.\(energy)")) }
                    }
                    LabeledContent("lookout.trackers.status") {
                        Text(vehicle.isActive ? "settings.vehicles.active" : "lookout.trackers.inactive")
                    }
                    if let source = vehicle.locationSource, source != "manual" {
                        LabeledContent("lookout.trackers.source") { Text(verbatim: t("lookout.trackers.sources.\(source)")) }
                    }
                }
                Section {
                    Button { router.push(.navigationSettings(section: "vehicles")) } label: {
                        Label("lookout.trackers.manage", systemImage: "gearshape")
                    }
                    .tint(.primary)
                }
            }
            .platterRows()
        }
        .listStyle(.insetGrouped)
        .groupedList()
        .listSectionSpacing(.compact)
        .environment(\.defaultMinListRowHeight, 44)
        .contentMargins(.top, 0, for: .scrollContent)
        .refreshable { await store.refresh() }
    }

    @ViewBuilder private func status(_ vehicle: UserVehicle, _ staleness: Vehicles.Staleness) -> some View {
        Group {
            if let updated = vehicle.locationUpdatedAt.flatMap(ISODate.parse), vehicle.lastKnownLocation != nil {
                HStack(spacing: 6) {
                    Circle().fill(staleness.isRecent ? Color.green : Color.orange).frame(width: 7, height: 7)
                    Text(verbatim: "\(t(staleness.isRecent ? "general.updated" : "general.lastSeen")) · \(TimeAgo.format(updated, absoluteAfterDays: .max))")
                }
            } else {
                Label("lookout.trackers.noLocationSet", systemImage: "mappin.slash")
            }
        }
        .font(.footnote.weight(.medium))
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .background(.fill.tertiary, in: Capsule())
    }

    private func directions(_ vehicle: UserVehicle) {
        guard let point = vehicle.lastKnownLocation else { return }
        var place = Place(id: "vehicle:\(vehicle.id)")
        place.name = AttributedValue(value: Vehicles.displayName(vehicle), sourceId: "vehicle")
        place.placeType = AttributedValue(value: "vehicle", sourceId: "vehicle")
        directions.directionsTo(place, at: point)
        router.push(.directions(DirectionsQuery(url: directions.query)))
    }
}
