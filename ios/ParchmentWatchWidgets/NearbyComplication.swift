import CoreLocation
import ParchmentKit
import SwiftUI
import WidgetKit

/// What's leaving nearby (31g): the nearest station's next two lines, or a departure the user is counting down.
struct NearbyComplication: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "app.parchment.watch.nearby", provider: NearbyProvider()) { entry in
            NearbyComplicationView(entry: entry)
                .containerBackground(.clear, for: .widget)
                .widgetURL(WatchDeepLink.nearby.url)
        }
        .configurationDisplayName(t("platform.widget.nearby.title"))
        .description(t("platform.widget.nearby.description"))
        .supportedFamilies([.accessoryRectangular])
    }
}

struct NearbyEntry: TimelineEntry {
    var date: Date
    var station: NearbyStation?
    var countdown: DepartureCountdown?
}

struct NearbyProvider: TimelineProvider {
    /// Saved stops and stations used within this distance make the widget relevant.
    static let relevantRadius: CLLocationDistance = 300

    func placeholder(in context: Context) -> NearbyEntry { NearbyEntry(date: .now) }

    func getSnapshot(in context: Context, completion: @escaping (NearbyEntry) -> Void) {
        completion(Self.entries(WatchGlancesFile.read(), now: .now).first ?? NearbyEntry(date: .now))
    }

    func getTimeline(in context: Context, completion: @escaping @Sendable (Timeline<NearbyEntry>) -> Void) {
        Task { @MainActor in
            let now = Date.now
            let glances = await Self.fresh(WatchGlancesFile.read(), now: now)
            completion(Timeline(entries: Self.entries(glances, now: now), policy: .after(now.addingTimeInterval(WatchGlances.nearbyMaxAge))))
        }
    }

    /// The Smart Stack raises it near a saved stop or a station the watch has shown.
    func relevance() async -> WidgetRelevance<Void> {
        let glances = WatchGlancesFile.read()
        let points = glances.savedStops + glances.nearby.map(\.coordinates)
        return WidgetRelevance(points.prefix(10).map { point in
            let region = CLCircularRegion(center: CLLocationCoordinate2D(latitude: point.lat, longitude: point.lng), radius: Self.relevantRadius,
                                          identifier: "\(point.lat),\(point.lng)")
            return WidgetRelevanceAttribute(context: .location(region))
        })
    }

    /// Departures older than 15 minutes are fetched again with the watch's session, from where the watch last was.
    @MainActor
    static func fresh(_ glances: WatchGlances, now: Date) async -> WatchGlances {
        guard now.timeIntervalSince(glances.nearbyAt ?? .distantPast) > WatchGlances.nearbyMaxAge, let here = glances.here,
              let api = SharedApi.client(server: glances.server),
              let stations = try? await NearbyDeparturesService.stations(near: here, api: api, now: now) else { return glances }
        WatchGlancesFile.update { $0.nearby = stations; $0.nearbyAt = now }
        return WatchGlancesFile.read()
    }

    /// An entry each time the board's first line changes, for the next half hour.
    static func entries(_ glances: WatchGlances, now: Date) -> [NearbyEntry] {
        let moments = [now] + (glances.nearby.first?.lines.flatMap(\.departures) ?? []).filter { $0 > now && $0 < now.addingTimeInterval(1800) }.sorted()
        return Array(Set(moments)).sorted().map { moment in
            let station = NearbyDepartures.at(moment, Array(glances.nearby.prefix(1))).first.flatMap { $0.lines.isEmpty ? nil : $0 }
            return NearbyEntry(date: moment, station: station, countdown: glances.liveCountdowns(now: moment).min { $0.departs < $1.departs })
        }
    }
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
                Text(.currentDate, format: .offset(to: next, allowedFields: [.hour, .minute], maxFieldCount: 1, sign: .never))
                    .monospacedDigit()
                    .foregroundStyle(line.realtime ? AnyShapeStyle(.tint) : AnyShapeStyle(.secondary))
            }
        }
        .accessibilityElement(children: .combine)
    }
}
