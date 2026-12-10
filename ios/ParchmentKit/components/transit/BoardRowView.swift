import SwiftUI

/// A board row outside the app (widget, Siri snippet): the bullet, where it's headed, and the next two runs, the first
/// green when live.
public struct BoardRowView: View {
    let row: BoardRows.Row
    let now: Date

    public init(row: BoardRows.Row, now: Date) {
        self.row = row
        self.now = now
    }

    public var body: some View {
        HStack(spacing: 8) {
            RouteBullet(label: row.route.shortName ?? "", color: row.route.color, textColor: row.route.textColor)
                .frame(minWidth: 44, alignment: .leading)
            Text(verbatim: row.headsign).font(.subheadline).lineLimit(1)
            Spacer(minLength: 6)
            HStack(alignment: .firstTextBaseline, spacing: 4) {
                if row.realtime {
                    Image(systemName: "dot.radiowaves.up.forward").font(.caption2.weight(.semibold)).foregroundStyle(.green)
                }
                BoardCountdown(date: row.departures[0], now: now)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(row.realtime ? Color.green : Color.primary)
                if row.departures.count > 1 {
                    BoardCountdown(date: row.departures[1], now: now).font(.caption).foregroundStyle(.secondary)
                }
            }
        }
        .frame(maxHeight: 26)
    }
}

/// "4 min" as the stop page says it, as of `now`. Static on purpose: a timeline steps it, since a self-updating timer
/// text has no fixed width and can't sit in a fixed-size row.
public struct BoardCountdown: View {
    let date: Date
    let now: Date

    public init(date: Date, now: Date) {
        self.date = date
        self.now = now
    }

    public var body: some View {
        Text(verbatim: TransitDepartures.countdown(minutes: Int(date.timeIntervalSince(now) / 60))
            ?? date.formatted(date: .omitted, time: .shortened))
            .monospacedDigit()
    }
}
