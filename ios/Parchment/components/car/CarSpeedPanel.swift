import ParchmentKit
import SwiftUI

/// The phone's speed panel on the car's map, where Maps puts it. CarPlay has no template for it, so it's drawn on the map
/// window. Guiding or roaming it reads guidance; otherwise the car's own speed, with no limit to compare.
struct CarSpeedPanel: View {
    private let store = GuidanceStore.shared
    private let location = LocationService.shared

    var body: some View {
        if guidesCar {
            if let readout = SpeedPanel.readout(store) { SpeedSigns(readout: readout) }
        } else if GuidanceSettingsStore.shared.guidance.speedDisplay.showsSpeedometer {
            SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { _ in
                if let readout = idleReadout { SpeedSigns(readout: readout) }
            }
        }
    }

    /// The phone guides a drive, which the car shows; anything else leaves the car on its own speed.
    private var guidesCar: Bool {
        if let session = store.session { return CarTrips.guides(session.segments, at: session.route.segment(at: store.puck?.s ?? 0)?.index ?? 0) }
        return store.roam?.mode == .driving
    }

    private var idleReadout: SpeedReadout? {
        guard let speed = location.measuredSpeed.value(at: Date().timeIntervalSince1970) else { return nil }
        return SpeedReadout.of(limitKmh: nil, speed: speed, profile: .of("driving"),
                               display: GuidanceSettingsStore.shared.guidance.speedDisplay, metric: AppStore.shared.unitSystem == .metric)
    }
}
