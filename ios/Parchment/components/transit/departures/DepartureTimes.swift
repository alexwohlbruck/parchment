import ParchmentKit
import SwiftUI

/// A direction's next runs, as Maps shows them: the next one large, the following ones small and secondary. A live
/// run is green with its mark; the first is green within a minute.
struct DepartureTimes: View {
    let departures: [TransitDepartures.BoardDeparture]
    let now: Date
    /// How many runs show.
    var count = 3
    /// Countdowns, else clock times (the tab's later runs).
    var countdown = true

    @Environment(\.locale) private var locale

    var body: some View {
        let shown = Array(departures.prefix(count))
        HStack(alignment: .firstTextBaseline, spacing: 4) {
            if let first = shown.first {
                time(first, soon: TransitDepartures.isSoon(first.departure, now: now))
                    .font(.title3.weight(.semibold).monospacedDigit())
                    .fixedSize()
            }
            if shown.count > 1 {
                // Later runs drop whole rather than truncating mid-time when the row is narrow.
                ViewThatFits(in: .horizontal) {
                    ForEach((1..<shown.count).reversed(), id: \.self) { last in
                        later(Array(shown[1...last])).fixedSize()
                    }
                    Color.clear.frame(width: 0, height: 0)
                }
                .font(.subheadline.monospacedDigit())
                .foregroundStyle(.secondary)
            }
        }
        .contentTransition(.numericText())
        .animation(.smooth, value: shown.map(label))
    }

    private func label(_ dep: TransitDepartures.BoardDeparture) -> String {
        countdown ? TransitDepartures.countdown(dep, now: now, locale: locale) : TransitDepartures.clockTime(dep.departure, now: now, locale: locale)
    }

    /// The following runs, a live one in green.
    private func later(_ deps: [TransitDepartures.BoardDeparture]) -> Text {
        deps.enumerated().reduce(Text(verbatim: "")) { text, item in
            let run = Text(verbatim: label(item.element))
            let styled = item.element.departure.realTime == true ? run.foregroundStyle(.green) : run
            return item.offset == 0 ? text + styled : text + Text(verbatim: ", ") + styled
        }
    }

    private func time(_ dep: TransitDepartures.BoardDeparture, soon: Bool) -> some View {
        HStack(alignment: .firstTextBaseline, spacing: 3) {
            Text(verbatim: label(dep))
                .foregroundStyle(soon || dep.departure.realTime == true ? Color.green : Color.primary)
            if dep.departure.realTime == true { RealtimeMark(delay: dep.departure.delay) }
        }
    }
}

/// One direction of a line: its bullet (when the row stands alone), where it's headed, and when it leaves. The bullet
/// opens the line and the rest follows the next run along it (`useOpenDeparture`), once the feed is known.
struct DepartureRow: View {
    let route: TransitDeparture.Route
    let direction: TransitDepartures.Direction
    let now: Date
    var at: Coordinates?
    var feedId: String?
    var showsBullet = true
    var count = 3
    /// The stop a lock-screen countdown names and opens; nil leaves the menu out.
    var countdownStop: DepartureLiveActivity.Stop?

    var body: some View {
        row
            .contextMenu {
                if let countdownStop, let next = direction.departures.first, DepartureLiveActivity.isAvailable {
                    Button("platform.departure.track", systemImage: "timer") {
                        DepartureLiveActivity.start(next.departure, route: route, headsign: direction.headsign, at: countdownStop)
                    }
                }
            }
    }

    private var row: some View {
        HStack(spacing: 12) {
            if showsBullet {
                TransitLineLink(feedId: feedId, routeId: route.id) {
                    StationRouteBullet(routeId: route.id, shortName: route.shortName, longName: route.longName, color: route.color,
                                       textColor: route.textColor, routeType: RouteType.Value(gtfs: route.type), at: at, size: .md)
                        .frame(minWidth: 32, minHeight: 44)
                        .contentShape(.rect)
                }
            }
            TransitLineLink(feedId: feedId, routeId: route.id, trip: nextRun) {
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 1) {
                        Text(verbatim: direction.headsign).font(.body).lineLimit(1)
                        if showsBullet, let line = lineName, line != direction.headsign {
                            Text(verbatim: line).font(.subheadline).foregroundStyle(.secondary).lineLimit(1)
                        }
                    }
                    Spacer(minLength: 8)
                    DepartureTimes(departures: direction.departures, now: now, count: count)
                }
                .frame(minHeight: 44)
                .contentShape(.rect)
            }
        }
        .accessibilityElement(children: .contain)
    }

    private var lineName: String? { route.longName?.nilIfEmpty ?? route.shortName?.nilIfEmpty }

    private var nextRun: String? { direction.departures.first.flatMap { TransitLine.runTrip($0.departure, feedId: feedId) } }
}
