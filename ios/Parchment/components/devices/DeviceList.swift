import ParchmentKit
import SwiftUI

/// `DeviceList.vue`, as Find My's Devices list: this device first, then the primary, then the rest by when they last
/// reported, with the offer to share from here when the primary is gone or quiet.
struct DeviceList: View {
    @Environment(MapStore.self) private var map
    @State private var removing: DeviceView?

    private let store = DevicesStore.shared
    private let sharing = LocationSharingStore.shared

    var body: some View {
        if let offer = Devices.offer(devices: store.devices, sharing: sharing.activeCount > 0, now: sharing.tick) {
            DeviceOffer(offer: offer)
        }
        Section {
            if !store.loaded && store.devices.isEmpty {
                ProgressView().frame(maxWidth: .infinity)
            } else if store.devices.isEmpty {
                ContentUnavailableView {
                    Label("friends.devices.empty", systemImage: "iphone")
                }
            }
            ForEach(store.sorted) { device in
                NavigationLink(value: AppRoute.deviceDetail(id: device.id)) {
                    DeviceRow(device: device, now: sharing.tick)
                }
                .contextMenu { if !device.isCurrent { actions(device) } }
                .swipeActions(edge: .trailing) {
                    if !device.isCurrent {
                        Button("friends.devices.remove", systemImage: "trash", role: .destructive) { removing = device }
                    }
                }
            }
        } header: {
            Text("friends.devices.title").textCase(nil)
        }
        .removeDeviceConfirmation($removing)
        .task { if !store.loaded { await store.load() } }
    }

    @ViewBuilder private func actions(_ device: DeviceView) -> some View {
        if let point = device.location?.coordinates {
            Button("friends.devices.showOnMap", systemImage: "mappin.and.ellipse") { map.frame(.fly(point, zoom: 15)) }
        }
        Button("friends.devices.update", systemImage: "arrow.clockwise") { Task { await store.locate(device.id) } }
        Button("friends.devices.remove", systemImage: "trash", role: .destructive) { removing = device }
    }
}

/// *When the primary goes away*: why nothing is shared, and the one tap that fixes it.
struct DeviceOffer: View {
    let offer: Devices.Offer
    private let store = DevicesStore.shared

    var body: some View {
        Section {
            VStack(alignment: .leading, spacing: 10) {
                Label {
                    Text(verbatim: message).font(.subheadline)
                } icon: {
                    Image(systemName: "location.slash").foregroundStyle(.orange)
                }
                Button {
                    Task { await store.makePrimary() }
                } label: {
                    Text(verbatim: DeviceActions.useThisTitle).frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .disabled(store.isSwitching)
            }
            .padding(.vertical, 4)
        }
    }

    private var message: String {
        switch offer {
        case .noPrimary: t("friends.devices.noPrimary")
        case .quiet(let name): t("friends.devices.primaryQuiet", ["name": name])
        }
    }
}

enum DeviceActions {
    /// "Use this iPhone as my location", named for this device.
    static var useThisTitle: String {
        let kind = Devices.kindKey(platform: .ios, formFactor: DevicesStore.formFactor)
        return t("friends.devices.useThis", ["kind": t("friends.devices.kind.\(kind)")])
    }
}

/// One device: the glyph disc with its battery ring, the name, whether it shares the location and when it last
/// reported, and the battery.
struct DeviceRow: View {
    let device: DeviceView
    var now: Date = .now

    var body: some View {
        HStack(spacing: 12) {
            DeviceDisc(device: device, size: 40, fresh: Devices.isFresh(device, now: now))
            VStack(alignment: .leading, spacing: 1) {
                HStack(spacing: 6) {
                    Text(verbatim: device.displayName).lineLimit(1)
                    if device.isCurrent {
                        Text("friends.devices.thisDevice").font(.footnote).foregroundStyle(.secondary)
                    }
                }
                Text(verbatim: subtitle)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                    .lineLimit(1)
            }
            Spacer(minLength: 8)
            if let battery = device.location?.battery {
                BatteryLabel(level: battery, charging: device.location?.batteryCharging == true)
            }
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }

    private var subtitle: String {
        let when = device.locationUpdatedAt.map { TimeAgo.format($0, now: now) } ?? t("friends.devices.noLocation")
        return device.isPrimary ? "\(t("friends.devices.primary")) · \(when)" : when
    }
}

struct BatteryLabel: View {
    let level: Double
    let charging: Bool

    var body: some View {
        HStack(spacing: 3) {
            if charging { Image(systemName: "bolt.fill").font(.caption2) }
            Text(verbatim: t("friends.devices.battery", ["n": Int((level * 100).rounded())]))
                .monospacedDigit()
        }
        .font(.footnote)
        .foregroundStyle(level <= 0.2 && !charging ? AnyShapeStyle(.red) : AnyShapeStyle(.secondary))
    }
}

/// The device glyph, filled while the location is fresh, with the battery as a ring around it, as Find My draws it.
struct DeviceDisc: View {
    let device: DeviceView
    var size: CGFloat = 40
    var fresh = true

    var body: some View {
        Image(systemName: device.systemImage)
            .font(.system(size: size * 0.42, weight: .medium))
            .foregroundStyle(fresh ? AnyShapeStyle(.white) : AnyShapeStyle(.secondary))
            .frame(width: size, height: size)
            .background(fresh ? AnyShapeStyle(.tint) : AnyShapeStyle(.fill.tertiary), in: Circle())
            .padding(size * 0.08)
            .overlay {
                if let battery = device.location?.battery {
                    Circle()
                        .trim(from: 0, to: battery)
                        .stroke(battery <= 0.2 ? Color.red : Color.green, style: StrokeStyle(lineWidth: max(2, size * 0.06), lineCap: .round))
                        .rotationEffect(.degrees(-90))
                }
            }
            .accessibilityHidden(true)
    }
}

extension View {
    /// `friends.devices.removeTitle` with its message and a destructive Remove.
    func removeDeviceConfirmation(_ device: Binding<DeviceView?>, then done: @escaping () -> Void = {}) -> some View {
        confirmationDialog(device.wrappedValue.map { t("friends.devices.removeTitle", ["name": $0.displayName]) } ?? "",
                           isPresented: Binding(get: { device.wrappedValue != nil }, set: { if !$0 { device.wrappedValue = nil } }),
                           titleVisibility: .visible, presenting: device.wrappedValue) { target in
            Button("friends.devices.remove", role: .destructive) {
                Task {
                    await DevicesStore.shared.remove(target.id)
                    done()
                }
            }
            Button("general.cancel", role: .cancel) {}
        } message: { _ in
            Text("friends.devices.removeConfirmation")
        }
    }
}
