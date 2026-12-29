import SwiftUI
import ParchmentKit

/// The posted limit and the speedometer, bottom left of the map (`SpeedPanel.vue`), from guidance's summary and puck.
struct SpeedPanel: View {
    let store: GuidanceStore
    /// The dash's larger sizes, for a roomy window.
    var dash = false

    var body: some View {
        if let readout = Self.readout(store) { SpeedSigns(readout: readout, dash: dash) }
    }

    /// Driving uses measured speed so that puck corrections never appear on the gauge.
    static func readout(_ store: GuidanceStore) -> SpeedReadout? {
        guard let summary = store.summary, let puck = store.puck, let route = store.followed else { return nil }
        let mode = GuidanceDisplay.travelMode(route, puck.s)
        let speed = TravelMode.canonical(mode) == "driving" ? store.measuredSpeed.value(at: Date().timeIntervalSince1970) : puck.speed
        return SpeedReadout.of(limitKmh: summary.speedLimitKmh, speed: speed, profile: ModeProfile.of(mode),
                               display: GuidanceSettingsStore.shared.guidance.speedDisplay, metric: AppStore.shared.unitSystem == .metric)
    }
}

/// A white LIMIT sign where speeds are in mph, a red-ringed disc in km/h, over the speedometer, on glass.
struct SpeedSigns: View {
    let readout: SpeedReadout
    var dash = false

    private let app = AppStore.shared
    private var metric: Bool { app.unitSystem == .metric }

    var body: some View {
        VStack(spacing: 6) {
            if let limit = readout.limit { sign(limit) }
            if let current = readout.current { gauge(current, level: readout.speeding) }
        }
        .padding(6)
        .frame(width: dash ? 84 : 68)
        .glassEffect(.regular, in: .rect(cornerRadius: 22))
    }

    @ViewBuilder
    private func sign(_ limit: Int) -> some View {
        if metric {
            Text(verbatim: "\(limit)")
                .font(.system(size: dash ? 28 : 22, weight: .bold).monospacedDigit())
                .foregroundStyle(.black)
                .frame(width: side, height: side)
                .background(.white, in: .circle)
                .overlay(Circle().strokeBorder(.red, lineWidth: 5))
        } else {
            VStack(spacing: 2) {
                Text("guidance.speed.limitSign").font(.system(size: dash ? 11 : 9, weight: .bold))
                Text(verbatim: "\(limit)").font(.system(size: dash ? 32 : 26, weight: .bold).monospacedDigit())
            }
            .foregroundStyle(.black)
            .frame(width: side, height: dash ? 76 : 60)
            .background(.white, in: .rect(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(.black, lineWidth: 2).padding(2))
        }
    }

    private var side: CGFloat { dash ? 72 : 56 }

    private func gauge(_ current: Int, level: Speeding) -> some View {
        VStack(spacing: 2) {
            Text(verbatim: "\(current)").font(.system(size: dash ? 32 : 26, weight: .bold).monospacedDigit())
            Text(LocalizedStringKey(metric ? "guidance.units.kmh" : "guidance.units.mph")).font(.system(size: dash ? 11 : 10)).opacity(level == .farOver ? 0.8 : 0.6)
        }
        .foregroundStyle(level == .farOver ? .white : level == .over ? .orange : .primary)
        .frame(width: side, height: side)
        .background(level == .farOver ? Color.red : .clear, in: .rect(cornerRadius: 16))
        .animation(.smooth, value: level)
    }
}
