#if DEBUG
import Foundation
import ParchmentKit
import SwiftUI

/// `-watch-fixture <name>`: the watch loads `WatchFixture`'s data with no phone or server, for screenshots.
enum LaunchFixture {
    static var name: String? { UserDefaults.standard.string(forKey: "watch-fixture") }
    /// `-watch-screen <name>` opens one screen at launch, as named in `path`, or `code` / `email` for sign-in.
    static var screen: String? { UserDefaults.standard.string(forKey: "watch-screen") }

    /// `-watch-typed-email`, `-watch-typed-code`, `-watch-typed-search`: submitted as if typed, because UI tests can't open
    /// the watch's system input sheet.
    /// Each is submitted once per launch.
    static func typed(_ field: String) -> String? {
        guard !submitted.contains(field) else { return nil }
        submitted.insert(field)
        return UserDefaults.standard.string(forKey: "watch-typed-\(field)")
    }

    private static var submitted: Set<String> = []

    /// The home stack for `screen`, opened on the fixture's first place.
    /// `-watch-text ax3` sets the largest accessibility text size, which the watch simulator can't set itself.
    static var textSize: DynamicTypeSize? { UserDefaults.standard.string(forKey: "watch-text") == "ax3" ? .accessibility3 : nil }

    private static var station: NearbyStation { WatchFixture.stations(now: .now)[0] }

    static var path: [WatchPage] {
        let work = WatchDestination(name: "Work", coordinates: Coordinates(lat: 40.7484, lng: -73.9857))
        return switch screen {
        case "saved": [.saved]
        case "route": [.route(work, subtitle: "350 5th Ave")]
        case "route-transit": [.route(WatchDestination(name: "Home", coordinates: Coordinates(lat: 40.6782, lng: -73.9442)), subtitle: "Crown Heights")]
        case "steps": [.route(work, subtitle: "350 5th Ave"), .steps(WatchFixture.route(to: work, mode: "walking").steps)]
        case "guidance", "trip", "guidance-map": [.guidance]
        case "account": [.account]
        case "nearby": [.nearby]
        case "line": [.nearby, .line(station: station, line: station.lines[2])]
        case "stop": [.nearby, .stop(.init(id: "gct", name: "Grand Central", coordinates: WatchFixture.here))]
        case "search": [.search]
        case "results": [.search, .results(.text("coffee"))]
        case "result": [.search, .results(.text("coffee")), .result(WatchFixture.search("coffee")[0])]
        case "collections": [.collections]
        case "collection": [.collections, .collection("lunch")]
        case "friends": [.friends]
        case "friend": [.friends, .friend("sam")]
        case "map": [.map(.here)]
        case "map-place": [.map(.place(work))]
        case "map-route": [.map(.place(work, route: WatchFixture.route(to: work, mode: "walking").path))]
        default: []
        }
    }
}
#endif
