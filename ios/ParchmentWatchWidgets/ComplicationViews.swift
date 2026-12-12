import ParchmentKit
import SwiftUI
import WidgetKit

// The complications' faces, apart from their providers so the watch app's debug gallery can draw every family.

/// Hands the family WidgetKit draws in to a view that takes it as a parameter.
struct FamilyReader<Content: View>: View {
    @Environment(\.widgetFamily) private var family
    let content: (WidgetFamily) -> Content

    var body: some View { content(family) }
}

struct LeaveByEntry: TimelineEntry {
    var date: Date
    var leave: WatchGlances.Leave?

    var status: LeaveByStatus? {
        leave.flatMap { LeaveByStatus.of(leave: $0.plan.leave, arrive: $0.plan.arrive, arriveBy: $0.destination.arriveBy, now: date) }
    }
}

struct LeaveByComplicationView: View {
    let entry: LeaveByEntry
    let family: WidgetFamily

    var body: some View {
        if let leave = entry.leave, let status = entry.status {
            switch family {
            case .accessoryCircular: circular(leave, status)
            case .accessoryCorner: corner(leave, status)
            case .accessoryInline: StatusText(status: status, now: entry.date)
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
            StatusText(status: status, now: entry.date)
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
            Text(verbatim: String(GlanceTimeline.minutesLeft(leave.plan.leave, now: entry.date)))
        }
        .gaugeStyle(.accessoryCircular)
        .widgetAccentable()
    }

    private func corner(_ leave: WatchGlances.Leave, _ status: LeaveByStatus) -> some View {
        Image(systemName: leave.destination.symbol)
            .font(.title3)
            .widgetAccentable()
            .widgetLabel {
                StatusText(status: status, now: entry.date)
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
}

/// *Leave in 6 min* as of the entry; *Leave now*; or how late.
private struct StatusText: View {
    let status: LeaveByStatus
    let now: Date

    var body: some View {
        switch status {
        case .leaveIn(let leave):
            Text(t("platform.widget.leaveBy.leaveIn", ["duration": DurationFormat.short(Double(GlanceTimeline.minutesLeft(leave, now: now) * 60))]))
        case .leaveNow: Text(t("platform.widget.leaveBy.leaveNow"))
        case .late(let minutes): Text(t("platform.widget.leaveBy.late", ["duration": DurationFormat.short(Double(minutes * 60))]))
        }
    }
}

struct NearbyEntry: TimelineEntry {
    var date: Date
    var station: NearbyStation?
    var countdown: DepartureCountdown?
}

struct NearbyComplicationView: View {
    let entry: NearbyEntry

    var body: some View {
        VStack(alignment: .leading) {
            if let countdown = entry.countdown {
                Text(verbatim: countdown.station)
                    .font(.headline)
                    .widgetAccentable()
                    .lineLimit(1)
                NearbyLine(line: countdown.line, departures: [countdown.departs], now: entry.date)
            } else if let station = entry.station {
                Text(verbatim: station.name)
                    .font(.headline)
                    .widgetAccentable()
                    .lineLimit(1)
                ForEach(station.lines.prefix(2)) { line in
                    NearbyLine(line: line, departures: Array(line.departures.prefix(1)), now: entry.date)
                }
            } else {
                Label(t("platform.widget.nearby.title"), systemImage: "tram.fill")
                    .font(.headline)
                    .widgetAccentable()
                Text(t("platform.widget.nearby.none"))
                    .foregroundStyle(.secondary)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// A bullet, where it's headed and its next run counting down.
private struct NearbyLine: View {
    let line: NearbyStation.Line
    let departures: [Date]
    let now: Date

    var body: some View {
        HStack {
            WidgetBullet(bullet: line.bullet)
            Text(verbatim: line.headsign)
                .lineLimit(1)
            Spacer(minLength: 0)
            if let next = departures.first {
                Text(verbatim: TransitDepartures.countdown(minutes: Int(next.timeIntervalSince(now) / 60)) ?? next.formatted(date: .omitted, time: .shortened))
                    .monospacedDigit()
                    .foregroundStyle(line.realtime ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
            }
        }
        .accessibilityElement(children: .combine)
    }
}

struct DirectionsHomeEntry: TimelineEntry {
    var date: Date
    var home: WatchGlances.Home?
}

struct DirectionsHomeView: View {
    let entry: DirectionsHomeEntry
    let family: WidgetFamily

    var body: some View {
        let time = entry.home?.seconds.map { DurationFormat.short($0) }
        Group {
            if family == .accessoryCorner {
                Image(systemName: "house.fill")
                    .font(.title3)
                    .widgetAccentable()
                    .widgetLabel { if let time { Text(verbatim: time) } }
            } else {
                ZStack {
                    AccessoryWidgetBackground()
                    VStack(spacing: 0) {
                        Image(systemName: "house.fill")
                            .font(time == nil ? .title3 : .body)
                            .widgetAccentable()
                        if let time {
                            Text(verbatim: time)
                                .font(.caption2)
                                .minimumScaleFactor(0.7)
                        }
                    }
                }
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel([t("platform.shortcuts.directionsHome"), time].compactMap { $0 }.joined(separator: ", "))
    }
}
