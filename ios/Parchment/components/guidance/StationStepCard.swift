import ParchmentKit
import SwiftUI

/// One step of a walk inside a station, in the banner's place (`StationStepCard.vue`): what to do, the level it leads to,
/// how far along the walk, and Next.
struct StationStepCard: View {
    let shown: StationGuideStore.Shown
    let text: String
    /// The station's own names for its levels, where its signs give them.
    var levelNames: [Double: String] = [:]
    let onNext: () -> Void
    /// The waiting card, compact, under the step in the same card.
    var below: AnyView?

    var body: some View {
        VStack(spacing: 0) {
            step
            if let below {
                Divider().overlay(.white.opacity(0.25)).padding(.horizontal, 20)
                below
            }
        }
        .foregroundStyle(.white)
        .modifier(BannerCard(fill: ManeuverBanner.fill))
    }

    private var step: some View {
        SwiftUI.TimelineView(.periodic(from: .now, by: 1)) { context in
            let view = StationProgressTracker.view(shown.state, shown.target, nowMs: context.date.timeIntervalSince1970 * 1000)
            HStack(alignment: .top, spacing: 14) {
                Image(systemName: StationWalkSteps.symbol(view.step))
                    .scaledFont(30, weight: .semibold, relativeTo: .largeTitle, cap: .accessibility2)
                    .frame(width: 40, height: 40)
                VStack(alignment: .leading, spacing: 4) {
                    if let level = StationGuidance.stepLevelLabel(view.step, names: levelNames) {
                        Text(verbatim: level).font(.footnote.weight(.semibold)).opacity(0.85)
                    }
                    Text(verbatim: text).scaledFont(22, weight: .semibold, relativeTo: .title2, cap: .accessibility2).lineLimit(3)
                    Text(verbatim: meta(view)).font(.subheadline).monospacedDigit().opacity(0.8).lineLimit(1)
                }
                Spacer(minLength: 0)
                Button(action: onNext) {
                    Text(view.next == nil ? "guidance.transit.station.done" : "guidance.transit.station.next")
                        .font(.headline).padding(.horizontal, 4).frame(minHeight: 30)
                }
                .buttonStyle(.bordered)
                .buttonBorderShape(.capsule)
                .tint(.white)
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 16)
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    /// "Big clock · 2/5 · 30 m to go".
    private func meta(_ view: StationProgressView) -> String {
        let landmark = view.step.landmark.flatMap { view.step.instruction.contains($0) ? nil : $0 }
        let pace: String? = if let metres = view.metresLeft {
            t("guidance.transit.station.left", ["distance": GuidanceText.distance(GuidanceDisplay.bannerDistance(metres, metric: AppStore.shared.unitSystem == .metric))])
        } else if let ms = view.advancesInMs {
            t("guidance.transit.station.advancesIn", ["duration": DurationFormat.short(ms / 1000)])
        } else {
            nil
        }
        return [landmark, t("guidance.transit.station.stepOf", ["n": view.index + 1, "total": view.total]), pace]
            .compactMap { $0 }.joined(separator: " · ")
    }
}
