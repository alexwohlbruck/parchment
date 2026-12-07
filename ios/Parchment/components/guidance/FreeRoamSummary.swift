import SwiftUI

/// The sheet's peek while roaming (`FreeRoamSummary.vue`): how long and how far so far, Where to?, and End.
struct FreeRoamSummary: View {
    let store: GuidanceStore
    let onWhereTo: () -> Void
    let onEnd: () -> Void

    private let app = AppStore.shared

    var body: some View {
        HStack(alignment: .center, spacing: 12) {
            if let roam = store.roam {
                VStack(alignment: .leading, spacing: 2) {
                    Text(LocalizedStringKey(String("guidance.free.title.\(roam.mode.rawValue)")))
                        .font(.system(size: 28, weight: .bold))
                    if store.puck != nil {
                        SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
                            Text(verbatim: detail(roam, now: context.date))
                        }
                        .font(.system(size: 15)).foregroundStyle(.secondary).monospacedDigit()
                    } else {
                        Text("guidance.waitingForLocation").font(.system(size: 15)).foregroundStyle(.secondary)
                    }
                }
            }
            Spacer(minLength: 0)
            Button(action: onWhereTo) {
                Image(systemName: "magnifyingglass").font(.headline).frame(width: 30, height: 30)
            }
            .buttonStyle(.bordered)
            .buttonBorderShape(.circle)
            .tint(.primary)
            .controlSize(.large)
            .accessibilityLabel(Text("guidance.free.whereTo"))
            Button(role: .destructive, action: onEnd) {
                Text("guidance.exitShort").font(.headline).frame(minWidth: 64)
            }
            .buttonStyle(.borderedProminent)
            .tint(.red)
            .buttonBorderShape(.capsule)
            .controlSize(.large)
            .accessibilityLabel(Text("guidance.exit"))
        }
    }

    /// "12 min · 3.4 km".
    private func detail(_ roam: GuidanceStore.Roam, now: Date) -> String {
        let distance = GuidanceDisplay.bannerDistance(roam.travelledMeters, metric: app.unitSystem == .metric)
        let elapsed = DurationFormat.long(max(0, now.timeIntervalSince(roam.startedAt)))
        return "\(elapsed) · \(distance.value) \(t("guidance.units.\(distance.unit.rawValue)"))"
    }
}

extension FreeMode {
    var symbol: String {
        switch self {
        case .driving: "car.fill"
        case .cycling: "bicycle"
        case .walking: "figure.walk"
        }
    }
}
