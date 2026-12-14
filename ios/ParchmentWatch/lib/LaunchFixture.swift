#if DEBUG
import Foundation
import ParchmentKit
import SwiftUI

/// `-watch-fixture <name>`: the watch loads `WatchFixture`'s data with no phone or server, for screenshots.
enum LaunchFixture {
    static var name: String? { UserDefaults.standard.string(forKey: "watch-fixture") }
    /// `-watch-screen <name>` opens one screen at launch, as named in `path` (`collection:<id>` for any collection), or `code` / `email` for sign-in.
    static var screen: String? { UserDefaults.standard.string(forKey: "watch-screen") }

    /// `-watch-typed-email`, `-watch-typed-code`, `-watch-typed-search`: submitted as if typed, because UI tests can't open
    /// the watch's system input sheet. `-watch-typed-share-arrival <handles>` shares arrival with them, comma-separated.
    /// Each is submitted once per launch.
    static func typed(_ field: String) -> String? {
        guard !submitted.contains(field) else { return nil }
        submitted.insert(field)
        return UserDefaults.standard.string(forKey: "watch-typed-\(field)")
    }

    private static var submitted: Set<String> = []

    /// `-watch-tiles-offline YES`: tile requests fail as with no connection and only saved areas draw from disk.
    static var tilesOffline: Bool { UserDefaults.standard.bool(forKey: "watch-tiles-offline") }

    /// True the first time a boolean launch argument is set, so a debug action runs once per launch.
    static func once(_ key: String) -> Bool {
        guard UserDefaults.standard.bool(forKey: key), !submitted.contains(key) else { return false }
        submitted.insert(key)
        return true
    }

    /// A recorded walk from home in NoDa: 210 m north, then 150 m east, a fix every 15 m.
    private static var walk: [Coordinates] {
        let home = Coordinates(lat: 35.2516592, lng: -80.8079316)
        let north = (1...14).map { Geodesy.offset(home, meters: Double($0) * 15, headingDeg: 0) }
        let east = (1...10).map { Geodesy.offset(north[13], meters: Double($0) * 15, headingDeg: 90) }
        return [home] + north + east
    }

    /// The map's debug actions, for screenshots the simulator can't tap to: `-watch-map-options YES` opens the options,
    /// `-watch-mark YES` marks where the watch is and opens its page, `-watch-backtrack record|retrace`.
    static func drive(map markHere: @escaping () -> Void, options: @escaping () -> Void) async {
        if once("watch-map-options") { options() }
        if once("watch-mark") {
            while MapLocationService.shared.fix == nil { try? await Task.sleep(for: .milliseconds(500)) }
            markHere()
            if let marked = MarkedLocationsStore.shared.locations.first { WatchRouter.shared.path.append(.marked(marked.id)) }
        }
        switch UserDefaults.standard.string(forKey: "watch-backtrack") {
        case "record" where !submitted.contains("watch-backtrack"):
            submitted.insert("watch-backtrack")
            BacktrackStore.shared.start()
        case "fixture" where !submitted.contains("watch-backtrack"):
            submitted.insert("watch-backtrack")
            BacktrackStore.shared.useFixture(walk)
            BacktrackStore.shared.retrace()
        case "retrace" where !submitted.contains("watch-backtrack"):
            submitted.insert("watch-backtrack")
            BacktrackStore.shared.retrace()
        default:
            break
        }
    }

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
        case "trails": [.search, .results(.category(WatchCategory.quick.first { $0.id == WatchCategory.trailsId }!))]
        case "result": [.search, .results(.text("coffee")), .result(WatchFixture.search("coffee")[0])]
        case "collections": [.collections]
        case "collection": [.collections, .collection("lunch")]
        case "friends": [.friends]
        case "friend": [.friends, .friend("sam")]
        case "route-charlotte": [.route(WatchDestination(name: "Discovery Place Science", coordinates: Coordinates(lat: 35.229578, lng: -80.840986)), subtitle: nil)]
        case "map": [.map(.here)]
        case "map-place": [.map(.place(work))]
        case "map-route": [.map(.place(work, route: WatchFixture.route(to: work, mode: "walking").path))]
        case let name? where name.hasPrefix("collection:"): [.collections, .collection(String(name.dropFirst("collection:".count)))]
        default: []
        }
    }
}
#endif
