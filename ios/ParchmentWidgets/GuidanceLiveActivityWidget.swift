import ActivityKit
import AppIntents
import ParchmentKit
import SwiftUI
import WidgetKit

/// Guidance on the lock screen, in the Dynamic Island, StandBy and the Watch Smart Stack: the next turn, its distance and
/// road, the arrival and how far along; for transit, the line's bullet, the stage, a countdown or the stops left, and a
/// stop-by-stop bar. Mute and End. A status replaces the turn with its headline; a stale card says to open the app.
struct GuidanceLiveActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: GuidanceActivityAttributes.self) { context in
            GuidanceCard(context: context)
                .activitySystemActionForegroundColor(.primary)
                .widgetURL(AppLinks.navigate)
        } dynamicIsland: { context in
            let state = context.state
            let transit = TransitPresentation(state)
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    Group {
                        if let line = transit?.line { ActivityBullet(line: line, size: .lg).fixedSize() } else { Maneuver(state: state, size: 40) }
                    }
                    .padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    Arrival(state: state, large: false)
                }
                DynamicIslandExpandedRegion(.center) {
                    Headline(state: state, transit: transit, large: false)
                }
                DynamicIslandExpandedRegion(.bottom) {
                    VStack(spacing: 10) {
                        ProgressBar(state: state, transit: transit)
                        Actions(state: state)
                    }
                    .padding(.top, 4)
                }
            } compactLeading: {
                if let line = transit?.line { IslandBullet(line: line) } else { Maneuver(state: state, size: 20) }
            } compactTrailing: {
                CompactTrailing(state: state, transit: transit).font(.caption.bold()).frame(maxWidth: 56)
            } minimal: {
                Minimal(state: state, transit: transit)
            }
            .widgetURL(AppLinks.navigate)
            .keylineTint(.green)
        }
        .supplementalActivityFamilies([.small, .medium])
    }
}

/// What a transit trip shows at its stage; nil outside transit or while guidance shows a status.
struct TransitPresentation {
    let line: ActivityLine
    let stage: GuidanceActivityAttributes.TransitState.Stage
    let state: GuidanceActivityAttributes.TransitState

    init?(_ content: GuidanceActivityAttributes.ContentState) {
        guard content.status == .navigating, let transit = content.transit else { return nil }
        line = transit.line
        stage = transit.stage
        state = transit
    }

    var isRiding: Bool { stage == .riding || stage == .getOff }
}

private struct GuidanceCard: View {
    let context: ActivityViewContext<GuidanceActivityAttributes>

    @Environment(\.activityFamily) private var family

    var body: some View {
        let state = context.state
        let transit = TransitPresentation(state)
        if family == .small {
            SmallCard(state: state, transit: transit)
        } else {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .center, spacing: 14) {
                    if let line = transit?.line { ActivityBullet(line: line, size: .lg).fixedSize() } else { Maneuver(state: state, size: 44) }
                    if context.isStale {
                        Text("guidance.background.stale").font(.headline)
                    } else {
                        Headline(state: state, transit: transit, large: true).layoutPriority(1)
                    }
                    Spacer(minLength: 0)
                    Arrival(state: state, large: true)
                }
                ProgressBar(state: state, transit: transit)
                Actions(state: state)
            }
            .padding(16)
        }
    }
}

/// When guidance gets there and how long is left. Countdowns and stops left are in the headline and the bar.
private struct Arrival: View {
    let state: GuidanceActivityAttributes.ContentState
    let large: Bool

    var body: some View {
        VStack(alignment: .trailing, spacing: large ? 2 : 0) {
            Text(state.arrival, style: .time).font(.headline).monospacedDigit()
            Text(verbatim: state.remaining).font(.caption).foregroundStyle(.secondary)
        }
        .fixedSize()
    }
}

/// The Watch Smart Stack and CarPlay's small card: the compact pair stacked.
private struct SmallCard: View {
    let state: GuidanceActivityAttributes.ContentState
    let transit: TransitPresentation?

    var body: some View {
        VStack(spacing: 4) {
            if let line = transit?.line { IslandBullet(line: line, dot: 20) } else { Maneuver(state: state, size: 28) }
            CompactTrailing(state: state, transit: transit).font(.headline)
        }
        .padding(8)
    }
}

/// The turn's distance and road, a status, or the transit stage's headline and detail.
private struct Headline: View {
    let state: GuidanceActivityAttributes.ContentState
    let transit: TransitPresentation?
    let large: Bool

    var body: some View {
        VStack(alignment: large ? .leading : .center, spacing: 1) {
            if let transit, transit.stage == .waiting, let departure = transit.state.departure {
                DepartsIn(date: departure).font(large ? .title3.bold() : .headline).lineLimit(1)
                detail(state.road)
            } else if let headline = state.headline {
                Text(verbatim: headline).font(large ? .title3.bold() : .headline).lineLimit(2)
                    .multilineTextAlignment(large ? .leading : .center)
                    .fixedSize(horizontal: false, vertical: true)
                detail(transit == nil ? nil : state.road)
            } else {
                Text(verbatim: state.distance).font(large ? .title.bold() : .title2.bold()).monospacedDigit().lineLimit(1)
                detail(state.road)
            }
        }
    }

    @ViewBuilder
    private func detail(_ text: String?) -> some View {
        if let text { Text(verbatim: text).font(large ? .subheadline : .caption).foregroundStyle(.secondary).lineLimit(1) }
    }
}

/// A transit stage's figure: the countdown before boarding, the stops left aboard, the get-off symbol at the stop.
private struct TransitTrailing: View {
    let transit: TransitPresentation

    @Environment(\.isLuminanceReduced) private var dimmed

    var body: some View {
        switch transit.stage {
        case .walkToStop, .transfer, .waiting:
            if let departure = transit.state.departure { Countdown(date: departure).multilineTextAlignment(.trailing) }
        case .riding:
            if let stops = transit.state.stopsLeft { StopsLeft(count: stops) }
        case .getOff:
            Image(systemName: "figure.walk.departure").foregroundStyle(dimmed ? Color.primary : Color.orange)
        }
    }
}

private struct CompactTrailing: View {
    let state: GuidanceActivityAttributes.ContentState
    let transit: TransitPresentation?

    var body: some View {
        if let transit {
            switch transit.stage {
            case .riding:
                if let stops = transit.state.stopsLeft {
                    HStack(spacing: 2) {
                        Image(systemName: "smallcircle.filled.circle")
                        Text(verbatim: String(stops)).monospacedDigit()
                    }
                }
            default:
                TransitTrailing(transit: transit)
            }
        } else {
            Text(verbatim: state.headline == nil ? state.distance : "").monospacedDigit()
        }
    }
}

private struct Minimal: View {
    let state: GuidanceActivityAttributes.ContentState
    let transit: TransitPresentation?

    var body: some View {
        if let transit {
            if !transit.isRiding, let departure = transit.state.departure {
                CountdownRing(date: departure) { IslandBullet(line: transit.line).scaleEffect(0.6) }
            } else {
                let total = transit.state.stopsTotal ?? 0
                ProgressRing(progress: total > 0 ? Double(transit.state.stopsPassed ?? 0) / Double(total) : nil) {
                    IslandBullet(line: transit.line).scaleEffect(0.6)
                }
            }
        } else {
            ProgressRing(progress: state.headline == nil ? state.stepProgress : nil) { Maneuver(state: state, size: 14) }
        }
    }
}

/// The stop-by-stop bar aboard; the route's progress otherwise.
private struct ProgressBar: View {
    let state: GuidanceActivityAttributes.ContentState
    let transit: TransitPresentation?

    var body: some View {
        if let transit, transit.isRiding, let total = transit.state.stopsTotal {
            HStack(spacing: 8) {
                StopProgressBar(passed: transit.state.stopsPassed ?? 0, total: total, color: transit.line.color)
                if let alight = transit.state.alightStop {
                    Text(verbatim: alight).font(.caption).foregroundStyle(.secondary).lineLimit(1).fixedSize()
                }
            }
        } else if let progress = state.progress {
            RouteProgressBar(progress: progress)
        }
    }
}

private struct Maneuver: View {
    let state: GuidanceActivityAttributes.ContentState
    let size: CGFloat

    var body: some View {
        if state.status == .arrived {
            Image(systemName: "flag.checkered").font(.system(size: size * 0.6, weight: .semibold)).frame(width: size, height: size)
        } else if let handoff = state.handoff.flatMap(HandoffKind.init(rawValue:)) {
            Image(systemName: handoff.symbol).font(.system(size: size * 0.6, weight: .semibold)).frame(width: size, height: size)
        } else if state.headline != nil {
            Image(systemName: state.status == .locationOff ? "location.slash.fill" : "arrow.triangle.turn.up.right.diamond.fill")
                .font(.system(size: size * 0.6, weight: .semibold)).frame(width: size, height: size)
        } else {
            ManeuverIconView(kind: ManeuverKind(rawValue: state.maneuver) ?? .straight, exit: state.roundaboutExit, size: size)
        }
    }
}

private struct Actions: View {
    let state: GuidanceActivityAttributes.ContentState

    var body: some View {
        HStack(spacing: 10) {
            Button(intent: ToggleGuidanceMuteIntent()) {
                Label(state.muted ? "guidance.background.unmute" : "guidance.background.mute",
                      systemImage: state.muted ? "speaker.slash.fill" : "speaker.wave.2.fill")
                    .frame(maxWidth: .infinity)
            }
            .tint(.secondary)
            Button(intent: EndGuidanceIntent()) {
                Text("guidance.exitShort").frame(maxWidth: .infinity)
            }
            .tint(.red)
        }
        .buttonStyle(.bordered)
        .buttonBorderShape(.capsule)
        .font(.subheadline.weight(.semibold))
    }
}
