import ParchmentKit
import SwiftUI
import WidgetKit

struct YourWeekEntry: TimelineEntry {
    enum Content {
        case week(WeekSummary, units: UnitSystem)
        case signedOut, needsHistory
    }

    let date: Date
    let content: Content
}

/// The app's summary of the week from the timeline; every hour.
struct YourWeekProvider: TimelineProvider {
    static let kind = "your-week"

    func placeholder(in context: Context) -> YourWeekEntry { YourWeekEntry(date: .now, content: .needsHistory) }

    func getSnapshot(in context: Context, completion: @escaping @Sendable (YourWeekEntry) -> Void) { completion(entry(now: .now)) }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<YourWeekEntry>) -> Void) {
        let now = Date.now
        completion(Timeline(entries: [entry(now: now)], policy: .after(now.addingTimeInterval(3600))))
    }

    private func entry(now: Date) -> YourWeekEntry {
        guard let snapshot = PlatformSnapshotFile.read() else { return YourWeekEntry(date: now, content: .signedOut) }
        guard let week = WidgetFeedFile.read().week else { return YourWeekEntry(date: now, content: .needsHistory) }
        return YourWeekEntry(date: now, content: .week(week, units: snapshot.units))
    }
}

struct YourWeekWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: YourWeekProvider.kind, provider: YourWeekProvider()) { entry in
            YourWeekView(entry: entry).containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("platform.widget.week.title")
        .description("platform.widget.week.description")
        .supportedFamilies([.systemSmall, .systemMedium])
    }
}

private struct YourWeekView: View {
    let entry: YourWeekEntry

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch entry.content {
        case .signedOut: WidgetMessage(text: "platform.widget.signIn")
        case .needsHistory: WidgetMessage(text: "platform.widget.week.needsHistory", systemImage: "point.topleft.down.to.point.bottomright.curvepath.fill")
        case .week(let week, let units):
            if family == .systemMedium {
                HStack(spacing: 18) {
                    ring(week, units: units)
                    days(week)
                }
                .widgetURL(AppLinks.path("/timeline"))
            } else {
                ring(week, units: units).widgetURL(AppLinks.path("/timeline"))
            }
        }
    }

    private func ring(_ week: WeekSummary, units: UnitSystem) -> some View {
        VStack(spacing: 8) {
            ZStack {
                Circle().stroke(.fill.tertiary, lineWidth: 9)
                Circle().trim(from: 0, to: YourWeek.ring(week))
                    .stroke(Color.accentColor.gradient, style: StrokeStyle(lineWidth: 9, lineCap: .round))
                    .rotationEffect(.degrees(-90))
                    .widgetAccentable()
                Text(verbatim: DistanceFormat.format(meters: week.distance, units: units, precision: 0))
                    .font(.system(size: 20, weight: .bold, design: .rounded)).lineLimit(1).minimumScaleFactor(0.6).padding(.horizontal, 12)
            }
            .frame(width: 96, height: 96)
            Text(verbatim: [t("platform.widget.week.places", count: week.places),
                            week.newPlaces > 0 ? t("platform.widget.week.newPlaces", count: week.newPlaces) : nil].compactMap { $0 }.joined(separator: " · "))
                .font(.caption.weight(.medium)).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.8)
        }
        .frame(maxWidth: family == .systemMedium ? nil : .infinity, maxHeight: .infinity)
    }

    /// A bar a day, stacked by mode in the app's mode colours, today's letter in the accent.
    private func days(_ week: WeekSummary) -> some View {
        let tallest = max(week.days.map(\.total).max() ?? 0, 1)
        let today = Calendar.current.startOfDay(for: entry.date)
        return VStack(alignment: .leading, spacing: 6) {
            Text("platform.widget.week.title").font(.footnote.weight(.semibold)).foregroundStyle(.secondary)
            HStack(alignment: .bottom, spacing: 8) {
                ForEach(week.days, id: \.start) { day in
                    VStack(spacing: 4) {
                        VStack(spacing: 1.5) {
                            Spacer(minLength: 0)
                            ForEach(WeekSummary.Mode.allCases.reversed(), id: \.self) { mode in
                                if let meters = day.distances[mode], meters > 0 {
                                    RoundedRectangle(cornerRadius: 2.5)
                                        .fill(Color(css: week.colors[mode] ?? "#888888"))
                                        .frame(height: max(3, 74 * meters / tallest))
                                }
                            }
                        }
                        .frame(maxWidth: .infinity, maxHeight: 74)
                        .background(alignment: .bottom) { RoundedRectangle(cornerRadius: 2.5).fill(.fill.quaternary).frame(height: 3) }
                        Text(verbatim: String(day.start.formatted(.dateTime.weekday(.narrow))))
                            .font(.caption2.weight(day.start == today ? .bold : .regular))
                            .foregroundStyle(day.start == today ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
                    }
                }
            }
        }
        .frame(maxWidth: .infinity)
    }
}
