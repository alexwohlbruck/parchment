import SwiftUI

/// `DirectionsLoading.vue`: a vehicle running along a route between two dots over "Finding trips…". With Reduce
/// Motion the track stays still.
struct DirectionsLoading: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    private static let width: CGFloat = 160
    private static let period = 1.6

    var body: some View {
        VStack(spacing: 16) {
            SwiftUI.TimelineView(AnimationTimelineSchedule(minimumInterval: nil, paused: reduceMotion)) { context in
                let phase = reduceMotion ? 0.5 : context.date.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: Self.period) / Self.period
                track(progress: CGFloat(phase))
            }
            .frame(width: Self.width, height: 24)
            .accessibilityHidden(true)
            Text("directions.findingTrips")
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 40)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(.updatesFrequently)
    }

    private func track(progress: CGFloat) -> some View {
        let x = Self.width * progress
        return ZStack(alignment: .leading) {
            Capsule().fill(.secondary.opacity(0.2)).frame(height: 4)
            Capsule().fill(.tint).frame(width: x, height: 4)
            Circle().strokeBorder(.secondary, lineWidth: 2).background(Circle().fill(Color(.systemBackground)))
                .frame(width: 10, height: 10)
            Circle().fill(.tint).frame(width: 10, height: 10).offset(x: Self.width - 10)
            LucideGlyph(name: "CarFront", size: 16)
                .foregroundStyle(.tint)
                .padding(3)
                .background(Circle().fill(Color(.systemBackground)))
                .offset(x: x - 11, y: -12)
        }
    }
}
