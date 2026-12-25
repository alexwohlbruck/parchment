import ParchmentKit
import SwiftUI
import WidgetKit

/// When to leave for where the user is headed next (31g), from the plan the watch app made.
struct LeaveByComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "app.parchment.watch.leaveBy", provider: LeaveByProvider()) { entry in
            FamilyReader { LeaveByComplicationView(entry: entry, family: $0) }
                .containerBackground(.clear, for: .widget)
                .widgetURL(WatchDeepLink.leaveBy.url)
        }
        .configurationDisplayName(t("platform.widget.leaveBy.title"))
        .description(t("platform.widget.leaveBy.description"))
        .supportedFamilies([.accessoryRectangular, .accessoryCircular, .accessoryInline, .accessoryCorner])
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
        let changes = leave.map { LeaveByStatus.changes(leave: $0.plan.leave, now: now) } ?? []
        let moments = Array(Set(GlanceTimeline.minutes(from: now, until: leave?.plan.leave) + changes)).sorted()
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
