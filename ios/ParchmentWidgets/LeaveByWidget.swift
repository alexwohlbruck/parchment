import AppIntents
import ParchmentKit
import SwiftUI
import WidgetKit

struct LeaveByEntry: TimelineEntry {
    enum Content {
        case plans(LeaveByDestination, mode: String, [LeavePlan], more: Bool)
        case noLocation(LeaveByDestination)
        case signedOut, noPlaces
    }

    let date: Date
    let content: Content
}

/// Plans to where the user most likely heads next, from the last fix the system shares. Entries only where the status
/// changes, as the countdown ticks on its own; asked again once the plan shown has gone, or every 15 minutes.
struct LeaveByProvider: TimelineProvider {
    static let kind = "leave-by"

    func placeholder(in context: Context) -> LeaveByEntry { LeaveByEntry(date: .now, content: .noPlaces) }

    func getSnapshot(in context: Context, completion: @escaping @Sendable (LeaveByEntry) -> Void) {
        Task { @MainActor in completion(await timeline().entries.first ?? placeholder(in: context)) }
    }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<LeaveByEntry>) -> Void) {
        Task { @MainActor in completion(await timeline()) }
    }

    @MainActor
    private func timeline(now: Date = .now) async -> Timeline<LeaveByEntry> {
        let once = { (content: LeaveByEntry.Content) in
            Timeline(entries: [LeaveByEntry(date: now, content: content)], policy: .after(LeaveByReload.next(after: now, leave: nil)))
        }
        guard let snapshot = PlatformSnapshotFile.read(), let api = SharedApi.client(snapshot) else { return once(.signedOut) }
        let here = WidgetLocation.last
        let feed = WidgetFeedFile.read()
        let ranked = LeaveByPrediction.rank(now: now, here: here, frequents: snapshot.frequents.map(LeaveByDestination.init),
                                            places: snapshot.places.map(LeaveByDestination.init), patterns: feed.patterns, trips: feed.trips)
        guard let destination = WidgetCycle.pick(ranked, widget: Self.kind, now: now) else { return once(.noPlaces) }
        guard let here else { return once(.noLocation(destination)) }
        let mode = TripMemoryFile.read().mode(to: destination.coordinates) ?? snapshot.mode ?? "driving"
        let plans = await WidgetSources.plans(from: here, to: destination, mode: mode, api: api, now: now)
        let more = ranked.count > 1
        let first = plans.first { LeaveByStatus.of(leave: $0.leave, arrive: $0.arrive, arriveBy: destination.arriveBy, now: now) != nil }
        let moments = [now] + plans.prefix(3).flatMap { LeaveByStatus.changes(leave: $0.leave, now: now) }.sorted()
        let entries = moments.map { LeaveByEntry(date: $0, content: .plans(destination, mode: mode, plans, more: more)) }
        return Timeline(entries: entries, policy: .after(LeaveByReload.next(after: now, leave: first?.leave)))
    }
}

struct LeaveByWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: LeaveByProvider.kind, provider: LeaveByProvider()) { entry in
            LeaveByView(entry: entry)
                .containerBackground(.fill.tertiary, for: .widget)
        }
        .configurationDisplayName("platform.widget.leaveBy.title")
        .description("platform.widget.leaveBy.description")
        .supportedFamilies([.systemSmall, .systemMedium, .accessoryRectangular, .accessoryCircular, .accessoryInline])
    }
}

struct LeaveByView: View {
    let entry: LeaveByEntry

    @Environment(\.widgetFamily) private var family

    var body: some View {
        switch entry.content {
        case .signedOut:
            WidgetMessage(text: "platform.widget.signIn")
        case .noPlaces:
            WidgetMessage(text: "platform.widget.noPlaces", systemImage: "house.fill")
        case .noLocation(let destination):
            LeaveByLayout(destination: destination, mode: nil, plans: [], now: entry.date, more: false)
        case .plans(let destination, let mode, let plans, let more):
            let upcoming = plans.filter { LeaveByStatus.of(leave: $0.leave, arrive: $0.arrive, arriveBy: destination.arriveBy, now: entry.date) != nil }
            LeaveByLayout(destination: destination, mode: mode, plans: upcoming, now: entry.date, more: more)
        }
    }
}

private struct LeaveByLayout: View {
    let destination: LeaveByDestination
    /// Nil without a fix.
    let mode: String?
    let plans: [LeavePlan]
    let now: Date
    let more: Bool

    @Environment(\.widgetFamily) private var family

    private var plan: LeavePlan? { plans.first }
    private var status: LeaveByStatus? {
        plan.flatMap { LeaveByStatus.of(leave: $0.leave, arrive: $0.arrive, arriveBy: destination.arriveBy, now: now) }
    }
    /// Driving, walking and cycling leave whenever you do: the time it takes is what matters.
    private var waits: Bool { plan.map { !$0.rides.isEmpty } ?? false }
    private var soon: Bool {
        if case .leaveIn(let leave) = status { return leave.timeIntervalSince(now) <= LeaveByStatus.soon }
        return status != nil
    }
    private var link: URL {
        destination.kind == .trip ? AppLinks.path(destination.path)
            : AppLinks.directions(to: .init(coordinates: destination.coordinates, name: destination.name, mode: mode))
    }

    var body: some View {
        content.widgetURL(link)
    }

    @ViewBuilder
    private var content: some View {
        switch family {
        case .accessoryInline: inline
        case .accessoryCircular: circular
        case .accessoryRectangular: rectangular
        case .systemMedium:
            VStack(alignment: .leading, spacing: 0) {
                header
                HStack(alignment: .top, spacing: 16) {
                    summary.frame(maxWidth: .infinity, alignment: .leading)
                    options.frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        default:
            VStack(alignment: .leading, spacing: 0) {
                header
                summary
            }
        }
    }

    private var header: some View {
        HStack(spacing: 6) {
            WidgetBadge(systemImage: destination.symbol)
            Text(verbatim: destination.name).font(.subheadline.weight(.semibold)).lineLimit(1)
            Spacer(minLength: 0)
            if more, family == .systemSmall || family == .systemMedium {
                Button(intent: NextWidgetItemIntent(widget: LeaveByProvider.kind)) {
                    Image(systemName: "arrow.forward.circle.fill").font(.title3).symbolRenderingMode(.hierarchical)
                }
                .buttonStyle(.plain)
                .foregroundStyle(.secondary)
                .accessibilityLabel(Text("platform.widget.next"))
            }
        }
    }

    private var summary: some View {
        VStack(alignment: .leading, spacing: 0) {
            Spacer(minLength: 4)
            if mode == nil {
                Text("platform.widget.noLocation").font(.subheadline).foregroundStyle(.secondary).lineLimit(3)
            } else if let plan {
                headline(plan)
                Spacer(minLength: 6)
                if family == .systemSmall { planLine(plan) } else { arrival(plan) }
            } else {
                Text("directions.noRoutes").font(.subheadline).foregroundStyle(.secondary).lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
    }

    private func arrival(_ plan: LeavePlan) -> some View {
        Text(verbatim: t("platform.widget.leaveBy.arrive", ["time": WidgetText.time(plan.arrive)]))
            .font(.caption).foregroundStyle(.secondary).lineLimit(1)
    }

    @ViewBuilder
    private func headline(_ plan: LeavePlan) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if !waits {
                Label { Text(verbatim: TravelModeEnum.title(plan.mode)) } icon: { Image(systemName: TravelModeEnum.symbol(plan.mode)) }
                    .font(.caption.weight(.medium)).foregroundStyle(.secondary)
                Text(verbatim: DurationFormat.long(plan.duration)).font(.system(size: 34, weight: .bold, design: .rounded)).lineLimit(1)
                    .minimumScaleFactor(0.6)
            } else {
                switch status {
                case .leaveIn(let leave):
                    let words = WidgetText.around("platform.widget.leaveBy.leaveIn", "duration")
                    if !words.before.isEmpty { Text(verbatim: words.before).font(.caption.weight(.medium)).foregroundStyle(soon ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary)) }
                    WidgetText.minutes(until: leave)
                        .font(.system(size: 34, weight: .bold, design: .rounded)).monospacedDigit()
                        .foregroundStyle(soon ? AnyShapeStyle(.tint) : AnyShapeStyle(.primary))
                        .lineLimit(1).minimumScaleFactor(0.6)
                        .widgetAccentable(soon)
                    if !words.after.isEmpty { Text(verbatim: words.after).font(.caption.weight(.medium)).foregroundStyle(.secondary) }
                case .late(let minutes):
                    Text(verbatim: t("platform.widget.leaveBy.late", ["duration": DurationFormat.long(Double(minutes) * 60)]))
                        .font(.title3.weight(.bold)).foregroundStyle(.red).lineLimit(2).minimumScaleFactor(0.7)
                default:
                    Text("platform.widget.leaveBy.leaveNow").font(.system(size: 28, weight: .bold, design: .rounded))
                        .foregroundStyle(.tint).lineLimit(1).minimumScaleFactor(0.6).widgetAccentable()
                }
            }
        }
    }

    /// `[Blue] 8:51 · arrive 9:14`, the boarding stop when there's room.
    private func planLine(_ plan: LeavePlan) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            if let ride = plan.rides.first {
                HStack(spacing: 4) {
                    ForEach(Array(plan.rides.prefix(3).enumerated()), id: \.offset) { _, ride in
                        WidgetBullet(bullet: ride.bullet)
                    }
                    Text(verbatim: WidgetText.time(ride.departs)).font(.caption.weight(.semibold)).monospacedDigit().lineLimit(1)
                }
            }
            Text(verbatim: t("platform.widget.leaveBy.arrive", ["time": WidgetText.time(plan.arrive)]))
                .font(.caption).foregroundStyle(.secondary).lineLimit(1)
        }
    }

    /// Each way to go: its lines, when it leaves and arrives, the first with where it boards.
    private var options: some View {
        VStack(alignment: .leading, spacing: 8) {
            ForEach(Array(plans.prefix(3).enumerated()), id: \.offset) { index, option in
                VStack(alignment: .leading, spacing: 1) {
                    HStack(spacing: 6) {
                        HStack(spacing: 2) {
                            ForEach(Array(option.rides.prefix(2).enumerated()), id: \.offset) { _, ride in WidgetBullet(bullet: ride.bullet) }
                            if option.rides.isEmpty { Image(systemName: TravelModeEnum.symbol(option.mode)).font(.caption) }
                        }
                        Text(verbatim: index == 0
                             ? "\(WidgetText.time(option.rides.first?.departs ?? option.leave)) → \(WidgetText.time(option.arrive))"
                             : t("platform.widget.leaveBy.or", ["depart": WidgetText.time(option.rides.first?.departs ?? option.leave),
                                                                "arrive": WidgetText.time(option.arrive)]))
                            .font(index == 0 ? .caption.weight(.semibold) : .caption)
                            .foregroundStyle(index == 0 ? .primary : .secondary)
                            .monospacedDigit().lineLimit(1).minimumScaleFactor(0.7)
                    }
                    if index == 0, let stop = option.rides.first?.from {
                        Text(verbatim: stop).font(.caption2).foregroundStyle(.secondary).lineLimit(1)
                    }
                }
            }
        }
        .frame(maxHeight: .infinity, alignment: .bottomLeading)
    }

    @ViewBuilder
    private var inline: some View {
        if let plan, case .leaveIn(let leave) = status, waits {
            let words = WidgetText.around("platform.widget.leaveBy.leaveIn", "duration")
            Text(verbatim: words.before + " ") + WidgetText.minutes(until: leave) + Text(verbatim: words.after.isEmpty ? "" : " " + words.after)
                + Text(verbatim: plan.rides.first.map { " · \($0.bullet.label) \(WidgetText.time($0.departs))" } ?? "")
        } else if let plan, waits, status != nil {
            Text("platform.widget.leaveBy.leaveNow")
        } else if let plan {
            Label {
                Text(verbatim: "\(destination.name) · \(DurationFormat.long(plan.duration))")
            } icon: {
                Image(systemName: TravelModeEnum.symbol(plan.mode))
            }
        } else {
            Text(verbatim: destination.name)
        }
    }

    @ViewBuilder
    private var circular: some View {
        if let plan, case .leaveIn(let leave) = status, waits {
            ProgressView(timerInterval: leave.addingTimeInterval(-30 * 60)...leave, countsDown: true) {
                Image(systemName: destination.symbol)
            } currentValueLabel: {
                Image(systemName: destination.symbol).font(.title3).widgetAccentable()
            }
            .progressViewStyle(.circular)
        } else {
            ZStack {
                AccessoryWidgetBackground()
                VStack(spacing: 0) {
                    Image(systemName: destination.symbol).font(.caption).widgetAccentable()
                    Text(verbatim: plan.map { waits ? t("platform.widget.leaveBy.leaveNow") : DurationFormat.compact($0.duration) } ?? "–")
                        .font(.caption.weight(.semibold)).lineLimit(1).minimumScaleFactor(0.6)
                }
            }
        }
    }

    private var rectangular: some View {
        VStack(alignment: .leading, spacing: 1) {
            Label(destination.name, systemImage: destination.symbol).font(.headline).widgetAccentable().lineLimit(1)
            if let plan {
                if waits, case .leaveIn(let leave) = status {
                    let words = WidgetText.around("platform.widget.leaveBy.leaveIn", "duration")
                    (Text(verbatim: words.before + " ") + WidgetText.minutes(until: leave) + Text(verbatim: words.after.isEmpty ? "" : " " + words.after))
                        .font(.body.weight(.semibold)).lineLimit(1)
                } else if waits {
                    Text("platform.widget.leaveBy.leaveNow").font(.body.weight(.semibold))
                } else {
                    Label { Text(verbatim: DurationFormat.long(plan.duration)) } icon: { Image(systemName: TravelModeEnum.symbol(plan.mode)) }
                        .font(.body.weight(.semibold))
                }
                Text(verbatim: [plan.rides.first.map { "\($0.bullet.label) \(WidgetText.time($0.departs))" },
                                t("platform.widget.leaveBy.arrive", ["time": WidgetText.time(plan.arrive)])].compactMap { $0 }.joined(separator: " · "))
                    .font(.caption).foregroundStyle(.secondary).lineLimit(1)
            } else {
                Text("platform.widget.noLocation").font(.caption).foregroundStyle(.secondary).lineLimit(2)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}
