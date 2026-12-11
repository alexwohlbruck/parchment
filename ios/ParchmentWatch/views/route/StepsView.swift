import ParchmentKit
import SwiftUI

/// The route's turns (31b): each arrow, instruction and distance, as the phone's step list.
struct StepsView: View {
    let steps: [WatchRoute.Step]

    @State private var contexts = WatchContextStore.shared

    var body: some View {
        List(steps) { step in
            Label {
                VStack(alignment: .leading) {
                    Text(verbatim: step.text)
                    if step.distance > 0 {
                        Text(verbatim: DistanceFormat.format(meters: step.distance, units: contexts.context?.settings.units ?? .device()))
                            .font(.footnote)
                            .foregroundStyle(.secondary)
                    }
                }
            } icon: {
                ManeuverGlyph(maneuver: step.maneuver)
            }
            .accessibilityElement(children: .combine)
        }
        .navigationTitle(t("guidance.menu.steps"))
    }
}
