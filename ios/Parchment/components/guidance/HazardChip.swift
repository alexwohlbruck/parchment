import SwiftUI

/// The next hazard on the route and how far it is, under the banner (`HazardChip.vue`); amber when it's serious.
struct HazardChip: View {
    let hazard: NavHazard
    let distance: Double

    private let app = AppStore.shared

    var body: some View {
        let spoken = GuidanceDisplay.bannerDistance(distance, metric: app.unitSystem == .metric)
        HStack(spacing: 8) {
            Image(systemName: HazardIcon.symbol(hazard.kind))
            Text(LocalizedStringKey(String("guidance.hazards.\(hazard.kind)")))
            HStack(spacing: 3) {
                Text(verbatim: spoken.value).monospacedDigit()
                Text(LocalizedStringKey(String("guidance.units.\(spoken.unit.rawValue)")))
            }
            .opacity(0.7)
        }
        .font(.subheadline.weight(.semibold))
        .foregroundStyle(serious ? .black : .primary)
        .padding(.horizontal, 14)
        .padding(.vertical, 8)
        .glassEffect(serious ? .regular.tint(.yellow) : .regular, in: .capsule)
    }

    private var serious: Bool { hazard.severity == "high" }
}
