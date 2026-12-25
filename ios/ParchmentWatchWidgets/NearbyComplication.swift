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

    /// An entry a minute, so the times count down, for as long as the board has runs or a countdown is going.
    static func entries(_ glances: WatchGlances, now: Date) -> [NearbyEntry] {
        let last = (glances.nearby.first?.lines.flatMap(\.departures) ?? []).max()
        let counting = glances.liveCountdowns(now: now).map { $0.departs.addingTimeInterval(DepartureCountdown.lead) }.max()
        let moments = GlanceTimeline.minutes(from: now, until: [last, counting].compactMap { $0 }.max())
        return moments.map { moment in
            let station = NearbyDepartures.at(moment, Array(glances.nearby.prefix(1))).first.flatMap { $0.lines.isEmpty ? nil : $0 }
            return NearbyEntry(date: moment, station: station, countdown: glances.liveCountdowns(now: moment).min { $0.departs < $1.departs })
        }
    }
}
