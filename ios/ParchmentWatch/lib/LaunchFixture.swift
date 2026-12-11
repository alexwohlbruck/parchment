#if DEBUG
import Foundation
import ParchmentKit

/// `-watch-fixture <name>`: the watch loads `WatchFixture`'s data with no phone or server, for screenshots.
enum LaunchFixture {
    static var name: String? { UserDefaults.standard.string(forKey: "watch-fixture") }
    /// `-watch-screen <name>` opens one screen at launch: `saved`, `route`, `steps`, `guidance`, `trip`, `account` or `code`.
    static var screen: String? { UserDefaults.standard.string(forKey: "watch-screen") }

    /// The home stack for `screen`, opened on the fixture's first place.
    static var path: [WatchPage] {
        let work = WatchDestination(name: "Work", coordinates: Coordinates(lat: 40.7484, lng: -73.9857))
        return switch screen {
        case "saved": [.saved]
        case "route": [.route(work, subtitle: "350 5th Ave")]
        case "route-transit": [.route(WatchDestination(name: "Home", coordinates: Coordinates(lat: 40.6782, lng: -73.9442)), subtitle: "Crown Heights")]
        case "steps": [.route(work, subtitle: "350 5th Ave"), .steps(WatchFixture.route(to: work, mode: "walking").steps)]
        case "guidance", "trip": [.guidance]
        case "account": [.account]
        default: []
        }
    }
}
#endif
