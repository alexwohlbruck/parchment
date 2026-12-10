import ParchmentKit
import SwiftUI

/// A mode's travel time, as `TravelTimeLabel.vue`: the number with a smaller unit, a pulsing pill while it loads, and
/// nothing (holding its height) when there's no time to show.
struct TravelTimeLabel: View {
    let time: TravelTime

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var pulsing = false

    var body: some View {
        ZStack {
            Text(verbatim: "0").font(.caption2).hidden()
            switch time {
            case .ready(let seconds):
                HStack(alignment: .firstTextBaseline, spacing: 1) {
                    ForEach(Array(DurationFormat.parts(seconds).enumerated()), id: \.offset) { _, part in
                        Text(part.value, format: .number).font(.caption.weight(.semibold))
                        Text(verbatim: part.unit).font(.caption2)
                    }
                }
                .monospacedDigit()
                .contentTransition(.numericText(value: seconds))
                .transition(.opacity)
            case .loading:
                Capsule()
                    .fill(.secondary.opacity(0.3))
                    .frame(width: 24, height: 6)
                    .opacity(pulsing ? 0.4 : 1)
                    .animation(reduceMotion ? nil : .easeInOut(duration: 0.8).repeatForever(), value: pulsing)
                    .onAppear { pulsing = true }
            case .noRoute, .unknown:
                EmptyView()
            }
        }
        .animation(.smooth, value: time)
    }
}
