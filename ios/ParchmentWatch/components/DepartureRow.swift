import ParchmentKit
import SwiftUI

/// One line and direction at a station (31d): its bullet, where it's headed, and the next two runs counting down.
struct DepartureRow: View {
    let station: NearbyStation
    let line: NearbyStation.Line
    let now: Date

    var body: some View {
        NavigationLink(value: WatchPage.line(station: station, line: line)) {
            VStack(alignment: .leading) {
                HStack {
                    LineBadge(bullet: line.bullet, alert: line.alert)
                    Text(verbatim: line.headsign)
                        .lineLimit(1)
                }
                DepartureTimes(departures: Array(line.departures.prefix(2)), realtime: line.realtime, now: now)
                    .font(.footnote)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(WatchNearby.spoken(line, now: now))
    }
}

/// "4, 12 min": live times in the accent with the live glyph, timetabled ones in secondary.
struct DepartureTimes: View {
    let departures: [Date]
    let realtime: Bool
    let now: Date

    var body: some View {
        let times = NearbyDepartures.times(departures, now: now)
        let text = [times.next, times.later].compactMap { $0 }.joined(separator: ", ")
        if realtime {
            Label(text, systemImage: "dot.radiowaves.up.forward")
                .foregroundStyle(.tint)
                .monospacedDigit()
        } else {
            Text(verbatim: text)
                .foregroundStyle(.secondary)
                .monospacedDigit()
        }
    }
}

/// A line's bullet (E2), at its own width beside the headsign since rail lines carry whole names, with the alert
/// glyph when an alert is in effect.
struct LineBadge: View {
    let bullet: LineBullet
    var alert = false

    var body: some View {
        RouteBullet(bullet)
            .fixedSize()
            .overlay(alignment: .topTrailing) {
                if alert {
                    Image(systemName: "exclamationmark.triangle.fill")
                        .symbolRenderingMode(.multicolor)
                        .font(.caption2)
                        .offset(x: 4, y: -4)
                        .accessibilityLabel(t("place.transit.alerts.title"))
                }
            }
    }
}
