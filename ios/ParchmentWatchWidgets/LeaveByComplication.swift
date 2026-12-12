import ParchmentKit
import SwiftUI
import WidgetKit

/// When to leave for where the user is headed next (31g), from the plan the watch app made.
struct LeaveByComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "app.parchment.watch.leaveBy", provider: LeaveByProvider()) { entry in
            LeaveByComplicationView(entry: entry)
                .containerBackground(.clear, for: .widget)
                .widgetURL(WatchDeepLink.leaveBy.url)
        }
        .configurationDisplayName(t("platform.widget.leaveBy.title"))
        .description(t("platform.widget.leaveBy.description"))
        .supportedFamilies([.accessoryRectangular, .accessoryCircular, .accessoryInline, .accessoryCorner])
    }
}

struct LeaveByEntry: TimelineEntry {
    var date: Date
    var leave: WatchGlances.Leave?

    var status: LeaveByStatus? {
        leave.flatMap { LeaveByStatus.of(leave: $0.plan.leave, arrive: $0.plan.arrive, arriveBy: $0.destination.arriveBy, now: date) }
    }
}

struct LeaveByProvider: TimelineProvider {
    func placeholder(in context: Context) -> LeaveByEntry { LeaveByEntry(date: .now) }

    func getSnapshot(in context: Context, completion: @escaping (LeaveByEntry) -> Void) {
        completion(LeaveByEntry(date: .now, leave: WatchGlancesFile.read().leave))
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<LeaveByEntry>) -> Void) {
        let now = Date.now
        let leave = WatchGlancesFile.read().leave
        let moments = [now] + (leave.map { LeaveByStatus.changes(leave: $0.plan.leave, now: now) } ?? [])
        completion(Timeline(entries: moments.map { LeaveByEntry(date: $0, leave: leave) },
                            policy: .after(LeaveByReload.next(after: now, leave: leave?.plan.leave))))
    }

    /// The Smart Stack raises it from an hour before leaving.
    func relevance() async -> WidgetRelevance<Void> {
        guard let leave = WatchGlancesFile.read().leave?.plan.leave, leave > .now else { return WidgetRelevance([]) }
        let window = DateInterval(start: leave.addingTimeInterval(-3600), end: leave.addingTimeInterval(LeaveByStatus.grace))
        return WidgetRelevance([WidgetRelevanceAttribute(context: .date(interval: window, kind: .scheduled))])
    }
}

struct LeaveByComplicationView: View {
    let entry: LeaveByEntry
    @Environment(\.widgetFamily) private var family

    var body: some View {
        if let leave = entry.leave, let status = entry.status {
            switch family {
            case .accessoryCircular: circular(leave, status)
            case .accessoryCorner: corner(leave, status)
            case .accessoryInline: StatusText(status: status, plan: leave.plan)
            default: rectangular(leave, status)
            }
        } else {
            empty
        }
    }

    private func rectangular(_ leave: WatchGlances.Leave, _ status: LeaveByStatus) -> some View {
        VStack(alignment: .leading) {
            Label(leave.destination.name, systemImage: leave.destination.symbol)
                .font(.headline)
                .widgetAccentable()
                .lineLimit(1)
            StatusText(status: status, plan: nil)
                .lineLimit(1)
            if let ride = leave.plan.rides.first {
                HStack {
                    WidgetBullet(bullet: ride.bullet)
                    Text(verbatim: [ride.departs.formatted(date: .omitted, time: .shortened), ride.from].compactMap { $0 }.joined(separator: " · "))
                        .foregroundStyle(.secondary)
                        .lineLimit(1)
                }
            } else {
                Text(t("guidance.background.eta", ["time": leave.plan.arrive.formatted(date: .omitted, time: .shortened)]))
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    /// The minutes in a gauge that empties toward the leave time.
    private func circular(_ leave: WatchGlances.Leave, _ status: LeaveByStatus) -> some View {
        Gauge(value: fraction(leave.plan.leave)) {
            Image(systemName: leave.destination.symbol)
        } currentValueLabel: {
            Text(minutes(leave.plan.leave))
        }
        .gaugeStyle(.accessoryCircular)
        .widgetAccentable()
    }

    private func corner(_ leave: WatchGlances.Leave, _ status: LeaveByStatus) -> some View {
        Image(systemName: leave.destination.symbol)
            .font(.title3)
            .widgetAccentable()
            .widgetLabel {
                StatusText(status: status, plan: nil)
            }
    }

    private var empty: some View {
        Image(systemName: "figure.walk.departure")
            .font(family == .accessoryCircular ? .title2 : .body)
            .widgetAccentable()
            .accessibilityLabel(t("platform.widget.leaveBy.title"))
    }

    /// The share of the last hour still to go before leaving.
    private func fraction(_ leave: Date) -> Double {
        min(1, max(0, leave.timeIntervalSince(entry.date) / 3600))
    }

    private func minutes(_ leave: Date) -> String {
        String(max(0, Int(leave.timeIntervalSince(entry.date) / 60)))
    }
}

/// *Leave in 6 min*, counting down by itself; *Leave now*; or how late.
private struct StatusText: View {
    let status: LeaveByStatus
    let plan: LeavePlan?

    var body: some View {
        switch status {
        case .leaveIn(let leave):
            if let plan {
                Text("\(CountdownText("platform.widget.leaveBy.leaveIn", to: leave)) · \(WatchLeaveBy.summary(plan))")
            } else {
                CountdownText("platform.widget.leaveBy.leaveIn", to: leave)
            }
        case .leaveNow: Text(t("platform.widget.leaveBy.leaveNow"))
        case .late(let minutes): Text(t("platform.widget.leaveBy.late", ["duration": DurationFormat.short(Double(minutes * 60))]))
        }
    }
}
