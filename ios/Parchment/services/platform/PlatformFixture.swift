#if DEBUG
#if !targetEnvironment(macCatalyst)
import ActivityKit
#endif
import AppIntents
import Foundation
import ParchmentKit
import UIKit
import WidgetKit

/// Sample data for the platform screenshots: a snapshot around Grand Central on production's public endpoints, and
/// Live Activities in each presentation's state.
enum PlatformFixture {
    static let snapshot = PlatformSnapshot(
        server: ServerPreset.production.url, userId: "fixture", units: .imperial, mode: "transit",
        frequents: [
            .init(id: "home", type: "home", name: t("library.types.home"), coordinates: Coordinates(lat: 40.6782, lng: -73.9442),
                  path: "/place/coords/40.6782/-73.9442"),
            .init(id: "work", type: "work", name: t("library.types.work"), coordinates: Coordinates(lat: 40.7484, lng: -73.9857),
                  path: "/place/coords/40.7484/-73.9857"),
        ],
        places: [
            .init(id: "gct", name: "Grand Central Terminal", address: "89 E 42nd St, New York", coordinates: Coordinates(lat: 40.7527, lng: -73.9772),
                  path: "/place/node/2017412013", collections: ["Commute"]),
            .init(id: "cafe", name: "Joe Coffee", address: "131 W 21st St, New York", coordinates: Coordinates(lat: 40.7420, lng: -73.9950),
                  path: "/place/coords/40.742/-73.995", collections: ["Coffee"]),
        ],
        stops: [
            .init(id: "gct", name: "Grand Central", coordinates: Coordinates(lat: 40.7527, lng: -73.9772), path: "/place/node/2017412013"),
            .init(id: "union", name: "14 St – Union Sq", coordinates: Coordinates(lat: 40.7347, lng: -73.9897),
                  path: "/place/location/14%20St%20%E2%80%93%20Union%20Sq/40.7347/-73.9897"),
        ],
        collections: [
            .init(id: "c1", name: "Coffee", icon: "Coffee", iconPack: "lucide", color: "amber", isPrivate: false),
            .init(id: "c2", name: "Commute", icon: "TrainFront", iconPack: "lucide", color: "cobalt", isPrivate: false),
            .init(id: "c3", name: "Date night", icon: "Heart", iconPack: "lucide", color: "rose", isPrivate: true),
        ]
    )

    static let entries: [SpotlightEntries.Entry] = [
        .init(path: "/routes/fixture-greenway", title: "Hudson River Greenway loop", kind: .route),
        .init(path: "/canvases/fixture-brooklyn", title: "Weekend in Brooklyn", kind: .canvas),
        .init(path: "/search?q=ramen", title: "ramen", kind: .recent),
    ]

    /// The widgets' side: a fix at Grand Central, and what each widget would have fetched there.
    static func widgets(now: Date) -> WidgetFixture {
        let at = { (minutes: Double) in now.addingTimeInterval(minutes * 60) }
        let four = LineBullet(label: "4", color: "00933C"), five = LineBullet(label: "5", color: "00933C")
        let a = LineBullet(label: "A", color: "0062CF"), s = LineBullet(label: "S", color: "808183")
        return WidgetFixture(writtenAt: now, here: Coordinates(lat: 40.7527, lng: -73.9772), plans: [
            "home": [
                LeavePlan(leave: at(6), arrive: at(38), mode: "transit", rides: [.init(bullet: four, departs: at(9), from: "Grand Central – 42 St")]),
                LeavePlan(leave: at(11), arrive: at(44), mode: "transit", rides: [.init(bullet: five, departs: at(14), from: "Grand Central – 42 St")]),
                LeavePlan(leave: at(15), arrive: at(51), mode: "transit",
                          rides: [.init(bullet: s, departs: at(18), from: "Grand Central"), .init(bullet: a, departs: at(26), from: "Times Sq")]),
            ],
            "work": [LeavePlan(leave: at(0), arrive: at(16), mode: "walking")],
        ], stations: WidgetFixture.grandCentral(at), problems: [
            LineProblem(line: WatchedLine(feedId: "mnr", routeId: "2", name: "Hudson", bullet: LineBullet(label: "Hudson", color: "009B3A")),
                        label: t("place.transit.alerts.effect.SIGNIFICANT_DELAYS"),
                        header: "Trains are running up to 15 minutes late after an earlier signal problem near Croton-Harmon.", severe: false),
            LineProblem(line: WatchedLine(feedId: "nyct", routeId: "7", name: "7 Flushing Local", bullet: LineBullet(label: "7", color: "B933AD")),
                        label: t("place.transit.alerts.effect.DETOUR"), header: "No 7 trains between Queensboro Plaza and 74 St.", severe: false),
        ])
    }

    /// Places near Grand Central, open now, with drawn stand-in photos.
    private static func wantToGo(now: Date) -> [WantToGoPlace] {
        let places: [(String, String, Double, Double, Double, [UIColor], String)] = [
            ("cafe", "Joe Coffee", 40.7547, -73.9780, 5, [.brown, .orange], "cup.and.saucer.fill"),
            ("ramen", "Totto Ramen", 40.7563, -73.9855, 3, [.systemRed, .systemOrange], "fork.knife"),
            ("books", "Kinokuniya", 40.7540, -73.9840, 2.5, [.systemTeal, .systemBlue], "books.vertical.fill"),
            ("park", "Bryant Park", 40.7536, -73.9832, 6, [.systemGreen, .systemMint], "leaf.fill"),
        ]
        return places.map { id, name, lat, lng, hours, colors, symbol in
            let file = "want-to-go-\(id).jpg"
            let size = CGSize(width: 600, height: 600)
            let format = UIGraphicsImageRendererFormat()
            format.scale = 1
            let jpeg = UIGraphicsImageRenderer(size: size, format: format).jpegData(withCompressionQuality: 0.85) { context in
                let gradient = CGGradient(colorsSpace: nil, colors: colors.map(\.cgColor) as CFArray, locations: nil)!
                context.cgContext.drawLinearGradient(gradient, start: .zero, end: CGPoint(x: size.width, y: size.height), options: [])
                let glyph = UIImage(systemName: symbol, withConfiguration: UIImage.SymbolConfiguration(pointSize: 160))?
                    .withTintColor(.white.withAlphaComponent(0.35), renderingMode: .alwaysOriginal)
                glyph?.draw(at: CGPoint(x: 300 - (glyph?.size.width ?? 0) / 2, y: 260 - (glyph?.size.height ?? 0) / 2))
            }
            try? AppGroup.write(jpeg, to: file)
            return WantToGoPlace(id: id, name: name, path: "/place/coords/\(lat)/\(lng)", coordinates: Coordinates(lat: lat, lng: lng), photo: file,
                                 open: [.init(start: now.addingTimeInterval(-3600), end: now.addingTimeInterval(hours * 3600))])
        }
    }

    /// A week of commuting by train, walking at lunch and a weekend drive.
    private static func week(now: Date) -> WeekSummary {
        let start = YourWeek.weekStart(now)
        let at = { (day: Int, hour: Double) in start.addingTimeInterval(Double(day) * 86_400 + hour * 3600) }
        var entries: [WeekEntry] = []
        for day in 0..<7 {
            if day < 5 {
                entries += [.segment(mode: "walking", start: at(day, 8), meters: 900), .segment(mode: "transit", start: at(day, 8.2), meters: 9_500),
                            .segment(mode: "walking", start: at(day, 12.5), meters: 1_800), .segment(mode: "transit", start: at(day, 17.5), meters: 9_500),
                            .stop(Coordinates(lat: 40.7484 + Double(day) * 0.002, lng: -73.9857), start: at(day, 12.6))]
            } else {
                entries += [.segment(mode: "driving", start: at(day, 11), meters: 32_000), .segment(mode: "cycling", start: at(day, 15), meters: 6_000)]
            }
            entries.append(.segment(mode: "walking", start: at(day - 7, 9), meters: 22_000))
        }
        var week = YourWeek.summary(entries, now: now)
        week.colors = [.walking: TravelModeColors.color("walking"), .cycling: TravelModeColors.color("cycling"),
                       .transit: TravelModeColors.color("transit"), .driving: TravelModeColors.color("driving")]
        return week
    }

    static func install() {
        if LaunchOptions.platformFixture {
            try? PlatformSnapshotFile.write(snapshot)
            WidgetFixtureFile.write(widgets(now: .now))
            var feed = WidgetFeedFile.read()
            feed.lines = [("4", "00933C"), ("5", "00933C"), ("6", "00933C"), ("7", "B933AD"), ("S", "808183")].map {
                WatchedLine(feedId: "nyct", routeId: $0.0, name: $0.0, bullet: LineBullet(label: $0.0, color: $0.1))
            }
            feed.wantToGoList = "Want to go"
            feed.wantToGo = wantToGo(now: .now)
            feed.friends = [
                ("sam", "Sam Rivera", "SR", "#2563EB", 40.7520, -73.9800, 4.0, "Midtown"),
                ("jo", "Jo Park", "JP", "#E11D48", 40.7503, -73.9722, 12.0, "Murray Hill"),
                ("ada", "Ada Okafor", "AO", "#059669", 40.7061, -73.9969, 35.0, "Financial District"),
                ("lee", "Lee Chen", "LC", "#7C3AED", 40.6782, -73.9442, 90.0, "Crown Heights"),
            ].map { WidgetFriend(handle: $0.0, name: $0.1, initials: $0.2, color: $0.3, coordinates: Coordinates(lat: $0.4, lng: $0.5),
                                 updatedAt: .now.addingTimeInterval(-$0.6 * 60), place: $0.7) }
            feed.week = week(now: .now)
            try? WidgetFeedFile.write(feed)
            Task {
                var drawn = WidgetFeedFile.read()
                await AroundYouSnapshots.draw(at: Coordinates(lat: 40.7527, lng: -73.9772), into: &drawn)
                try? WidgetFeedFile.write(drawn)
                WidgetCenter.shared.reloadAllTimelines()
            }
            WidgetCenter.shared.reloadAllTimelines()
            ParchmentAppShortcuts.updateAppShortcutParameters()
            Task {
                QuickActions.update(snapshot)
                await SpotlightIndex.replace(places: snapshot.places, collections: [], entries: entries)
            }
        }
        #if !targetEnvironment(macCatalyst)
        if let kinds = LaunchOptions.activityPreview, !LaunchOptions.consumed("activity-preview") {
            endActivities()
            for kind in kinds.split(separator: ",") { startActivity(String(kind)) }
            Task { await expandAfterDelay() }
        }
        #endif
    }

    #if !targetEnvironment(macCatalyst)
    /// An alert presents the expanded island, which the Simulator won't open on a long press.
    private static func expandAfterDelay() async {
        try? await Task.sleep(for: .seconds(8))
        let alert = AlertConfiguration(title: "Grand Central", body: "", sound: .default)
        if let activity = Activity<DepartureActivityAttributes>.activities.first {
            await activity.update(activity.content, alertConfiguration: alert)
        } else if let activity = Activity<GuidanceActivityAttributes>.activities.first {
            await activity.update(activity.content, alertConfiguration: alert)
        }
    }

    private static func endActivities() {
        for activity in Activity<GuidanceActivityAttributes>.activities { Task { await activity.end(nil, dismissalPolicy: .immediate) } }
        for activity in Activity<DepartureActivityAttributes>.activities { Task { await activity.end(nil, dismissalPolicy: .immediate) } }
    }

    private static let lineA = ActivityLine(name: "A", color: "0062CF", textColor: "FFFFFF", mode: "1")
    private static let line7 = ActivityLine(name: "7", color: "B933AD", textColor: "FFFFFF", mode: "1")
    private static let newHaven = ActivityLine(TransitDeparture.Route(id: "3", shortName: "6502", longName: "New Haven", color: "0039A6",
                                                                      textColor: "FFFFFF", type: 2),
                                               curated: PortolanBullet(label: "New Haven", color: "EE0034", shape: "rounded", mode: "regional"))

    private static func startActivity(_ kind: String) {
        let arrival = Date.now.addingTimeInterval(18 * 60)
        switch kind {
        case "departure":
            let attributes = DepartureActivityAttributes(stop: "Times Sq – 42 St", line: line7, headsign: "Flushing – Main St",
                                                         path: "/place/coords/40.7553/-73.9869")
            let state = DepartureActivityAttributes.ContentState(departure: .now.addingTimeInterval(6 * 60 + 20), realtime: true, delayMinutes: 2)
            _ = try? Activity.request(attributes: attributes, content: ActivityContent(state: state, staleDate: nil))
        case "departure-rail":
            let attributes = DepartureActivityAttributes(stop: "Grand Central", line: newHaven, headsign: "New Haven", path: "/place/node/2017412013")
            let state = DepartureActivityAttributes.ContentState(departure: .now.addingTimeInterval(8 * 60 + 40), realtime: true)
            _ = try? Activity.request(attributes: attributes, content: ActivityContent(state: state, staleDate: nil))
        case "transit-waiting":
            var state = GuidanceActivityAttributes.ContentState(status: .navigating, maneuver: "straight", distance: "", road: "A → Far Rockaway",
                                                                headline: nil, arrival: arrival, remaining: "18 min", muted: false, progress: 0.2)
            state.transit = .init(stage: .waiting, line: lineA, departure: .now.addingTimeInterval(4 * 60 + 30), stopsTotal: 6,
                                  alightStop: "Jay St – MetroTech", boardStop: "14 St")
            request(state, mode: "transit")
        case "transit-waiting-rail":
            var state = GuidanceActivityAttributes.ContentState(status: .navigating, maneuver: "straight", distance: "", road: "New Haven → New Haven",
                                                                headline: nil, arrival: arrival, remaining: "1 hr 52 min", muted: false, progress: 0.1)
            state.transit = .init(stage: .waiting, line: newHaven, departure: .now.addingTimeInterval(6 * 60), stopsTotal: 9,
                                  alightStop: "New Haven Union Station", boardStop: "Grand Central")
            request(state, mode: "transit")
        case "transit-riding":
            var state = GuidanceActivityAttributes.ContentState(status: .navigating, maneuver: "straight", distance: "",
                                                                road: "Next: Canal St · 3 stops", headline: "Get off at Jay St – MetroTech",
                                                                arrival: arrival, remaining: "12 min", muted: false, progress: 0.55)
            state.transit = .init(stage: .riding, line: lineA, stopsLeft: 3, stopsTotal: 6, alightStop: "Jay St – MetroTech", boardStop: "14 St")
            request(state, mode: "transit")
        default:
            let state = GuidanceActivityAttributes.ContentState(status: .navigating, maneuver: "right", distance: "500 ft", road: "W 42nd St",
                                                                arrival: arrival, remaining: "18 min", muted: false, progress: 0.35, stepProgress: 0.6)
            request(state, mode: "driving")
        }
    }

    private static func request(_ state: GuidanceActivityAttributes.ContentState, mode: String) {
        _ = try? Activity.request(attributes: GuidanceActivityAttributes(destination: "Grand Central", mode: mode),
                                  content: ActivityContent(state: state, staleDate: .now.addingTimeInterval(3600)))
    }
    #endif
}
#endif
