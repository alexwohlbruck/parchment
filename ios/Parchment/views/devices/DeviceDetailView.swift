import ParchmentKit
import SwiftUI

/// `DeviceDetail.vue`, as Find My's device card: where it last reported, its battery and system, Update location,
/// and on this device the switch to share from here.
struct DeviceDetailView: View {
    @Environment(DirectionsStore.self) private var directions
    @Environment(MapStore.self) private var map
    @Environment(Router.self) private var router
    let route: AppRoute

    @State private var flown = false
    @State private var removing: DeviceView?

    private let store = DevicesStore.shared
    private let sharing = LocationSharingStore.shared

    private var id: String {
        if case .deviceDetail(let id) = route { return id }
        return ""
    }

    private var device: DeviceView? { store.device(id) }

    var body: some View {
        Group {
            if let device {
                content(device)
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .pageBar(title: Text(verbatim: device?.displayName ?? ""))
        .navigationBarTitleDisplayMode(.inline)
        .removeDeviceConfirmation($removing) { router.replace(with: .lookout) }
        .task(id: id) {
            store.openDeviceId = id
            if !store.loaded { await store.load() }
            guard device != nil else { return router.replace(with: .lookout) }
            fly()
        }
        .onChange(of: device?.location?.coordinates) { _, _ in fly() }
        .onDisappear { if store.openDeviceId == id { store.openDeviceId = nil } }
    }

    private func content(_ device: DeviceView) -> some View {
        List {
            Group {
                Section { hero(device) }
                    .listRowBackground(Color.clear)
                    .listRowInsets(EdgeInsets(top: 0, leading: 16, bottom: 8, trailing: 16))
                Section {
                    if let battery = device.location?.battery {
                        LabeledContent("friends.detail.battery") {
                            BatteryLabel(level: battery, charging: device.location?.batteryCharging == true)
                        }
                    }
                    LabeledContent("friends.devices.lastReport") {
                        Text(verbatim: device.locationUpdatedAt.map { TimeAgo.format($0, now: sharing.tick, absoluteAfterDays: .max) }
                            ?? t("friends.devices.noLocation"))
                    }
                    if let os = device.osVersion {
                        LabeledContent("friends.devices.system") {
                            Text(verbatim: "\(device.platform == .ios ? (device.formFactor == .tablet ? "iPadOS" : "iOS") : "Android") \(os)")
                        }
                    }
                    if let version = device.appVersion {
                        LabeledContent("friends.devices.appVersion") { Text(verbatim: version) }
                    }
                }
                if device.isCurrent, !device.isPrimary {
                    Section {
                        Button {
                            Task { await store.makePrimary() }
                        } label: {
                            Text(verbatim: DeviceActions.useThisTitle).frame(maxWidth: .infinity)
                        }
                        .actionButton(.primary)
                        .disabled(store.isSwitching)
                        .listRowBackground(Color.clear)
                        .listRowInsets(EdgeInsets())
                    }
                }
                if !device.isCurrent {
                    Section {
                        Button("friends.devices.remove", role: .destructive) { removing = device }
                            .frame(maxWidth: .infinity)
                    }
                }
            }
            .platterRows()
        }
        .listStyle(.insetGrouped)
        .groupedList()
        .listSectionSpacing(.compact)
        .environment(\.defaultMinListRowHeight, 44)
        .contentMargins(.top, 0, for: .scrollContent)
        .refreshable { await store.load() }
    }

    private func hero(_ device: DeviceView) -> some View {
        VStack(spacing: 6) {
            DeviceDisc(device: device, size: 80, fresh: Devices.isFresh(device, now: sharing.tick))
            Text(verbatim: device.displayName)
                .font(.title2.bold())
                .multilineTextAlignment(.center)
            if let model = device.info?.model, model != device.displayName {
                Text(verbatim: model).font(.subheadline).foregroundStyle(.secondary)
            }
            if device.isPrimary {
                Label("friends.devices.primary", systemImage: "location.fill")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            status(device)
            HStack(spacing: 10) {
                Button { directions(device) } label: {
                    Label("friends.detail.directions", systemImage: "arrow.triangle.turn.up.right.diamond").lineLimit(1).frame(maxWidth: .infinity)
                }
                .actionButton(.primary)
                .disabled(device.location == nil || device.isCurrent)
                Button { Task { await store.locate(device.id) } } label: {
                    Text("friends.devices.update").lineLimit(1).minimumScaleFactor(0.85).frame(maxWidth: .infinity)
                }
                .actionButton()
                .disabled(store.isUpdating(device.id, now: sharing.tick))
            }
            .controlSize(.large)
            .padding(.top, 10)
        }
        .frame(maxWidth: .infinity)
    }

    @ViewBuilder private func status(_ device: DeviceView) -> some View {
        Group {
            if store.isUpdating(device.id, now: sharing.tick) {
                HStack(spacing: 6) {
                    ProgressView().controlSize(.mini)
                    Text("friends.devices.updating")
                }
            } else if let updated = device.locationUpdatedAt {
                let fresh = Devices.isFresh(device, now: sharing.tick)
                HStack(spacing: 6) {
                    Circle().fill(fresh ? Color.green : Color.orange).frame(width: 7, height: 7)
                    Text(verbatim: "\(t(fresh ? "friends.detail.recentlySeen" : "friends.detail.lastSeen")) · \(TimeAgo.format(updated, now: sharing.tick, absoluteAfterDays: .max))")
                }
            } else {
                Label("friends.devices.noLocation", systemImage: "mappin.slash")
            }
        }
        .font(.footnote.weight(.medium))
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .background(.fill.tertiary, in: Capsule())
    }

    private func fly() {
        guard !flown, let point = device?.location?.coordinates else { return }
        flown = true
        map.frame(.fly(point, zoom: 15))
    }

    private func directions(_ device: DeviceView) {
        guard let point = device.location?.coordinates else { return }
        var place = Place(id: "device:\(device.id)")
        place.name = AttributedValue(value: device.displayName, sourceId: "device")
        place.placeType = AttributedValue(value: "device", sourceId: "device")
        directions.directionsTo(place, at: point)
        router.push(.directions(DirectionsQuery(url: directions.query)))
    }
}
