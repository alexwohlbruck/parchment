import SwiftUI

/// The posted limit and the speedometer, bottom left of the map (`SpeedPanel.vue`): a white LIMIT sign where speeds
/// are in mph, a red-ringed disc in km/h.
struct SpeedPanel: View {
    let store: GuidanceStore

    private let app = AppStore.shared
    private let settings = GuidanceSettingsStore.shared
    private var metric: Bool { app.unitSystem == .metric }

    var body: some View {
        if let summary = store.summary, let puck = store.puck, let session = store.session {
            let profile = ModeProfile.of(GuidanceDisplay.travelMode(session.route, puck.s))
            let display = settings.guidance.speedDisplay
            let limit = summary.speedLimitKmh.flatMap { profile.speedLimit && display.showsLimit ? GuidanceDisplay.postedLimit(kmh: $0, metric: metric) : nil }
            let current = SpeedDisplay.displaySpeed(puck.speed, metric: metric)
            let speedometer = profile.speedometer && display.showsSpeedometer
            if limit != nil || speedometer {
                VStack(spacing: 6) {
                    if let limit { sign(limit) }
                    if speedometer { gauge(current, level: Speeding(current: Double(current), limit: limit.map(Double.init))) }
                }
                .padding(6)
                .frame(width: 68)
                .glassEffect(.regular, in: .rect(cornerRadius: 22))
            }
        }
    }

    @ViewBuilder
    private func sign(_ limit: Int) -> some View {
        if metric {
            Text(verbatim: "\(limit)")
                .font(.system(size: 22, weight: .bold).monospacedDigit())
                .foregroundStyle(.black)
                .frame(width: 56, height: 56)
                .background(.white, in: .circle)
                .overlay(Circle().strokeBorder(.red, lineWidth: 5))
        } else {
            VStack(spacing: 2) {
                Text("guidance.speed.limitSign").font(.system(size: 9, weight: .bold))
                Text(verbatim: "\(limit)").font(.system(size: 26, weight: .bold).monospacedDigit())
            }
            .foregroundStyle(.black)
            .frame(width: 56, height: 60)
            .background(.white, in: .rect(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).strokeBorder(.black, lineWidth: 2).padding(2))
        }
    }

    private func gauge(_ current: Int, level: Speeding) -> some View {
        VStack(spacing: 2) {
            Text(verbatim: "\(current)").font(.system(size: 26, weight: .bold).monospacedDigit())
            Text(LocalizedStringKey(metric ? "guidance.units.kmh" : "guidance.units.mph")).font(.system(size: 10)).opacity(level == .farOver ? 0.8 : 0.6)
        }
        .foregroundStyle(level == .farOver ? .white : level == .over ? .orange : .primary)
        .frame(width: 56, height: 56)
        .background(level == .farOver ? Color.red : .clear, in: .rect(cornerRadius: 16))
        .animation(.smooth, value: level)
    }
}
