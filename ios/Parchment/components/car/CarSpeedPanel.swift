import ParchmentKit
import SwiftUI

/// The phone's speed panel on the car's map, where Maps puts it. CarPlay has no template for it, so it's drawn on the map
/// window. Guiding or roaming it reads guidance; otherwise the car's own speed, with no limit to compare.
struct CarSpeedPanel: View {
    private let store = GuidanceStore.shared
    private let location = LocationService.shared

    var body: some View {
        if let readout = SpeedPanel.readout(store) ?? idleReadout { SpeedSigns(readout: readout) }
    }

    private var idleReadout: SpeedReadout? {
        guard store.session == nil, let fix = location.location, fix.speed >= 0 else { return nil }
        return SpeedReadout.of(limitKmh: nil, speed: fix.speed, profile: .of("driving"),
                               display: GuidanceSettingsStore.shared.guidance.speedDisplay, metric: AppStore.shared.unitSystem == .metric)
    }
}
