import Charts
import ParchmentKit
import SwiftUI

/// Heights along a route (31n): a filled area, and where you are on it during guidance.
struct ElevationChart: View {
    let profile: RouteElevation
    var position: Double?
    let metric: Bool

    static let height = 56.0

    var body: some View {
        Chart {
            ForEach(Array(zip(profile.distances, profile.elevations).enumerated()), id: \.offset) { _, sample in
                AreaMark(x: .value("distance", sample.0), yStart: .value("floor", floor), yEnd: .value("elevation", sample.1))
                    .foregroundStyle(Color.accentColor.opacity(0.35))
                LineMark(x: .value("distance", sample.0), y: .value("elevation", sample.1))
                    .foregroundStyle(Color.accentColor)
            }
            if let position {
                RuleMark(x: .value("position", position))
                    .foregroundStyle(.white)
                    .lineStyle(StrokeStyle(lineWidth: 2))
            }
        }
        .chartXAxis(.hidden)
        .chartYScale(domain: floor...ceiling)
        .chartYAxis {
            AxisMarks(values: [profile.lowest, profile.highest]) { value in
                AxisValueLabel {
                    if let metres = value.as(Double.self) { Text(verbatim: DistanceFormat.elevation(metres, metric: metric)) }
                }
            }
        }
        .frame(height: Self.height)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(t("watch.route.profile"))
        .accessibilityValue(ClimbText.text(profile, metric: metric))
    }

    private var span: Double { max(profile.highest - profile.lowest, 20) }
    private var floor: Double { profile.lowest - span * 0.1 }
    private var ceiling: Double { profile.highest + span * 0.1 }
}

/// *↑ 320 m ↓ 140 m*.
enum ClimbText {
    static func text(_ profile: RouteElevation, metric: Bool) -> String {
        t("watch.route.ascent", ["ascent": DistanceFormat.elevation(profile.ascent, metric: metric),
                                 "descent": DistanceFormat.elevation(profile.descent, metric: metric)])
    }
}
