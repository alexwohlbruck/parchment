import SwiftUI

/// Public spots near the destination (`ParkingPanel.vue` on `PickList.vue`), shortest walk first. Picking one ends
/// the ride there and walks the rest.
struct ParkingPanel: View {
    let parking: ParkingStore
    let onFound: () -> Void
    let onDone: () -> Void

    private let markers = GuidanceResultsStore.shared

    var body: some View {
        List {
            if parking.isLoading && parking.options.isEmpty {
                ForEach(0..<3, id: \.self) { _ in
                    HStack(spacing: 12) {
                        Circle().frame(width: 32, height: 32)
                        VStack(alignment: .leading, spacing: 4) {
                            Text(verbatim: "Parking lot name")
                            Text(verbatim: "Garage · Paid").font(.subheadline)
                        }
                    }
                    .redacted(reason: .placeholder)
                    .frame(minHeight: 44)
                }
            } else {
                ForEach(parking.options) { option in row(option) }
            }
        }
        .overlay {
            if !parking.isLoading && parking.options.isEmpty {
                ContentUnavailableView(LocalizedStringKey(emptyKey), systemImage: parking.failed ? "exclamationmark.triangle" : "parkingsign")
            }
        }
        .contentMargins(.top, 4, for: .scrollContent)
        .navigationTitle("guidance.menu.parking")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await parking.find()
            markers.show(parking.listedPlaces) { id in
                if let option = parking.options.first(where: { $0.id == id }) { pick(option) }
            }
            if !parking.options.isEmpty { onFound() }
        }
        .onDisappear { markers.clear() }
    }

    private var emptyKey: String {
        parking.failed ? "guidance.parking.unavailable" : "guidance.parking.\(parking.destination?.vehicle.rawValue ?? "car").empty"
    }

    private func row(_ option: ParkingOption) -> some View {
        Button { pick(option) } label: {
            HStack(spacing: 12) {
                ItemIcon(option.kind == .rack || option.kind == .lockers || option.kind == .shelter ? "bicycle" : "parking", iconPack: .maki,
                         size: .sm, variant: .solid, customColor: CategoryPaletteStore.shared.color(option.category, dark: false), shape: .circle)
                VStack(alignment: .leading, spacing: 2) {
                    Text(verbatim: title(option)).foregroundStyle(.primary).lineLimit(1)
                    if let detail = detail(option) {
                        Text(verbatim: detail).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                Spacer(minLength: 8)
                if parking.parking == option.id {
                    ProgressView()
                } else {
                    VStack(alignment: .trailing, spacing: 0) {
                        Text(verbatim: t("guidance.pick.minutes", ["n": max(1, Int((option.walkSeconds / 60).rounded()))]))
                            .font(.body.weight(.semibold)).monospacedDigit().foregroundStyle(.primary)
                        Text("guidance.pick.walk").font(.caption).foregroundStyle(.secondary)
                    }
                }
            }
            .foregroundStyle(.primary)
            .frame(minHeight: 44)
        }
        .disabled(parking.parking != nil)
        .opacity(parking.parking != nil && parking.parking != option.id ? 0.5 : 1)
    }

    private func kind(_ option: ParkingOption) -> String { t("guidance.parking.kinds.\(option.kind.rawValue)") }

    private func title(_ option: ParkingOption) -> String { option.name ?? kind(option) }

    private func detail(_ option: ParkingOption) -> String? {
        let parts = [option.address != option.name ? option.address : nil,
                     option.name != nil ? kind(option) : nil,
                     option.paid.map { t($0 ? "guidance.parking.paid" : "guidance.parking.free") }].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    private func pick(_ option: ParkingOption) {
        guard parking.parking == nil else { return }
        Task {
            if await parking.park(option, label: title(option)) { onDone() } else { BannerStore.shared.error(t("guidance.parking.failed")) }
        }
    }
}

/// Parking offered as the drive nears its end (`ParkingOffer.vue`).
struct ParkingOfferCard: View {
    let destination: ParkingDestination
    let onFind: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: destination.vehicle == .bike ? "bicycle" : "parkingsign")
                .font(.headline)
                .foregroundStyle(.white)
                .frame(width: 32, height: 32)
                .background(.blue, in: .circle)
            Text(verbatim: title).font(.headline).lineLimit(2).frame(maxWidth: .infinity, alignment: .leading)
            Button(action: onFind) {
                Text("guidance.parking.find").font(.headline).padding(.horizontal, 6).frame(minHeight: 36)
            }
            .buttonStyle(.glassProminent)
            .buttonBorderShape(.capsule)
            .tint(.blue)
            Button(action: onDismiss) {
                Image(systemName: "xmark").font(.subheadline.weight(.semibold)).frame(width: 44, height: 44)
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text("guidance.parking.dismiss"))
        }
        .padding(.leading, 12)
        .padding(.trailing, 4)
        .padding(.vertical, 6)
        .glassEffect(.regular, in: .rect(cornerRadius: 26))
    }

    private var title: String {
        destination.label.map { t("guidance.parking.\(destination.vehicle.rawValue).near", ["place": $0]) }
            ?? t("guidance.parking.\(destination.vehicle.rawValue).nearby")
    }
}
