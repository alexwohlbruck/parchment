#if DEBUG
import Foundation

/// `-watch-fixture <name>`: the watch loads `WatchFixture`'s data with no phone or server, for screenshots.
enum LaunchFixture {
    static var name: String? { UserDefaults.standard.string(forKey: "watch-fixture") }
}
#endif
