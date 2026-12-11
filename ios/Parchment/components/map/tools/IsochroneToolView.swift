import ParchmentKit
import SwiftUI

/// Travel time's panel (`IsochroneTool.vue`): mode, direction, reach and rings, then the bands reached.
struct IsochroneToolView: View {
    @Environment(MapToolsStore.self) private var tools
    private var store: IsochroneStore { tools.isochrone }

    private static let modes: [(IsochroneMode, String, LocalizedStringKey)] = [
        (.walk, "figure.walk", "isochrone.modeWalk"), (.bike, "bicycle", "isochrone.modeBike"),
        (.car, "car.fill", "isochrone.modeCar"), (.transit, "tram.fill", "isochrone.modeTransit"),
    ]

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Picker("isochrone.title", selection: Binding(get: { store.mode }, set: { store.setMode($0) })) {
                ForEach(Self.modes, id: \.0) { mode, symbol, label in
                    Image(systemName: symbol).accessibilityLabel(Text(label)).tag(mode)
                }
            }
            .pickerStyle(.segmented)

            Picker("isochrone.title", selection: Binding(get: { store.arriveBy }, set: { store.setArriveBy($0) })) {
                Text("isochrone.fromHere").tag(false)
                Text("isochrone.toHere").tag(true)
            }
            .pickerStyle(.segmented)

            VStack(spacing: 4) {
                LabeledContent("isochrone.reach") {
                    Text(verbatim: t("isochrone.minutes", ["count": store.maxMinutes])).monospacedDigit()
                }
                .font(.subheadline)
                Slider(value: Binding(get: { Double(store.maxMinutes) }, set: { store.setMaxMinutes(Int($0.rounded())) }),
                       in: Double(Isochrone.minMinutes)...Double(Isochrone.maxMinutes(for: store.mode)), step: Double(Isochrone.minuteStep))
                    .sensoryFeedback(.selection, trigger: store.maxMinutes)
                    .accessibilityValue(Text(verbatim: t("isochrone.minutes", ["count": store.maxMinutes])))
            }

            HStack {
                Text("isochrone.bands").font(.subheadline)
                Spacer()
                Picker("isochrone.bands", selection: Binding(get: { store.bandCount }, set: { store.setBandCount($0) })) {
                    ForEach(Isochrone.bandCounts, id: \.self) { count in
                        Text(verbatim: "\(count)").accessibilityLabel(Text(verbatim: t("isochrone.bandsCount", ["count": count]))).tag(count)
                    }
                }
                .pickerStyle(.segmented)
                .fixedSize()
            }
            .frame(minHeight: 44)

            Divider()
            result
        }
    }

    @ViewBuilder
    private var result: some View {
        if !store.bands.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Grid(alignment: .leading, horizontalSpacing: 12, verticalSpacing: 10) {
                    ForEach(Array(stride(from: 0, to: store.bands.count, by: 3)), id: \.self) { start in
                        GridRow {
                            ForEach(store.bands[start..<min(start + 3, store.bands.count)], id: \.bucket) { band in
                                cell(band)
                            }
                        }
                    }
                }
                .opacity(store.status == .loading ? 0.5 : 1)
                if store.mode == .transit, let stops = store.meta?.reachableStops {
                    Text(verbatim: t("isochrone.stopsReachable", ["count": stops])).font(.footnote).foregroundStyle(.secondary)
                }
            }
        } else if store.status == .error {
            VStack(alignment: .leading, spacing: 8) {
                Text(store.failure == .unreachable ? "isochrone.unreachable" : "isochrone.errorGeneric")
                    .font(.subheadline).foregroundStyle(.secondary)
                Button { store.retry() } label: { Label("isochrone.retry", systemImage: "arrow.clockwise") }
                    .buttonStyle(.bordered)
            }
        } else {
            Text(store.status == .loading ? "isochrone.loading" : "isochrone.empty")
                .font(.subheadline).foregroundStyle(.secondary)
                .frame(minHeight: 44, alignment: .leading)
        }
    }

    private func cell(_ band: IsochroneBand) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(spacing: 6) {
                RoundedRectangle(cornerRadius: 3).fill(Theme.primary.opacity(band.opacity)).frame(width: 12, height: 12)
                Text(verbatim: t("isochrone.minutes", ["count": Int(band.durationMinutes.rounded())]))
                    .font(.subheadline.weight(.medium)).monospacedDigit()
            }
            Text(verbatim: Measure.formatArea(band.reachableAreaSquareMeters, tools.units.system, locale: MapToolsStore.locale))
                .font(.caption).foregroundStyle(.secondary).monospacedDigit()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .accessibilityElement(children: .combine)
    }
}
