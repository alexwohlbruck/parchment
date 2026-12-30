import ActivityKit
import AppIntents
import ParchmentKit
import SwiftUI
import WidgetKit

/// The countdown to one departure: the bullet, the line and where it's headed, the stop, a countdown that ticks on its
/// own and the clock time, marked live or scheduled. Departed once the run has left.
struct DepartureLiveActivityWidget: Widget {
    var body: some WidgetConfiguration {
        ActivityConfiguration(for: DepartureActivityAttributes.self) { context in
            DepartureCard(context: context)
                .activitySystemActionForegroundColor(.primary)
                .widgetURL(AppLinks.path(context.attributes.path))
        } dynamicIsland: { context in
            let departure = context.state.departure
            return DynamicIsland {
                DynamicIslandExpandedRegion(.leading) {
                    ActivityBullet(line: context.attributes.line, size: .lg).fixedSize().padding(.leading, 4)
                }
                DynamicIslandExpandedRegion(.trailing) {
                    VStack(alignment: .trailing, spacing: 0) {
                        DepartureFigure(context: context).font(.headline)
                        Text(departure, style: .time).font(.caption).foregroundStyle(.secondary).monospacedDigit()
                    }
                    .padding(.trailing, 4)
                }
                DynamicIslandExpandedRegion(.center) {
                    VStack(spacing: 1) {
                        Text(verbatim: context.attributes.headsign).font(.headline).lineLimit(1)
                        Text(verbatim: context.attributes.stop).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
                DynamicIslandExpandedRegion(.bottom) {
                    HStack {
                        Freshness(state: context.state, stale: context.isStale)
                        Spacer()
                        StopButton()
                    }
                    .padding(.top, 4)
                }
            } compactLeading: {
                IslandBullet(line: context.attributes.line)
            } compactTrailing: {
                DepartureFigure(context: context).font(.caption.bold()).frame(maxWidth: 52)
            } minimal: {
                CountdownRing(date: departure) { IslandBullet(line: context.attributes.line).scaleEffect(0.6) }
            }
            .widgetURL(AppLinks.path(context.attributes.path))
            .keylineTint(Color(css: context.attributes.line.color, fallback: .green))
        }
        .supplementalActivityFamilies([.small, .medium])
    }
}

private struct DepartureCard: View {
    let context: ActivityViewContext<DepartureActivityAttributes>

    @Environment(\.activityFamily) private var family

    var body: some View {
        if family == .small {
            VStack(spacing: 4) {
                IslandBullet(line: context.attributes.line, dot: 20)
                DepartureFigure(context: context).font(.headline)
            }
            .padding(8)
        } else {
            VStack(alignment: .leading, spacing: 12) {
                HStack(alignment: .center, spacing: 12) {
                    ActivityBullet(line: context.attributes.line, size: .lg).fixedSize()
                    VStack(alignment: .leading, spacing: 1) {
                        DepartureHeadline(context: context).font(.title3.bold()).lineLimit(1)
                        Text(verbatim: context.attributes.headsign).font(.subheadline).lineLimit(1)
                        Text(verbatim: context.attributes.stop).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                    }
                    .layoutPriority(1)
                    Spacer(minLength: 0)
                    Text(context.state.departure, style: .time).font(.headline).monospacedDigit().fixedSize().layoutPriority(2)
                }
                HStack {
                    Freshness(state: context.state, stale: context.isStale)
                    Spacer()
                    StopButton()
                }
            }
            .padding(16)
        }
    }
}

/// The countdown, or Departed once the run has left.
private struct DepartureFigure: View {
    let context: ActivityViewContext<DepartureActivityAttributes>

    var body: some View {
        if context.isStale || context.state.departure <= .now {
            Text("platform.departure.departed")
        } else {
            Countdown(date: context.state.departure)
        }
    }
}

/// "Departs in 4:32", or Departed once the run has left.
private struct DepartureHeadline: View {
    let context: ActivityViewContext<DepartureActivityAttributes>

    var body: some View {
        if context.isStale || context.state.departure <= .now {
            Text("platform.departure.departed")
        } else {
            DepartsIn(date: context.state.departure)
        }
    }
}

/// Live, with how late it runs, or Scheduled.
private struct Freshness: View {
    let state: DepartureActivityAttributes.ContentState
    let stale: Bool

    @Environment(\.isLuminanceReduced) private var dimmed

    var body: some View {
        if state.realtime && !stale {
            HStack(spacing: 4) {
                Image(systemName: "dot.radiowaves.up.forward").foregroundStyle(dimmed ? Color.primary : Color.green)
                Text("platform.departure.live")
                if let delay = TransitDepartures.delayPhrase(state.delayMinutes.map { Double($0 * 60) }) {
                    Text(verbatim: "· \(delay)").foregroundStyle(.secondary)
                }
            }
            .font(.footnote.weight(.medium))
        } else {
            Text("platform.departure.scheduled").font(.footnote).foregroundStyle(.secondary)
        }
    }
}

private struct StopButton: View {
    var body: some View {
        Button(intent: EndDepartureCountdownIntent()) {
            Text("platform.departure.stop")
        }
        .buttonStyle(.bordered)
        .buttonBorderShape(.capsule)
        .tint(.secondary)
        .font(.subheadline.weight(.semibold))
    }
}
