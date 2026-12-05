#if DEBUG
import Foundation

/// Launch arguments that open the app in a given state, for screenshots. Debug builds only.
enum LaunchOptions {
    static var route: String? { UserDefaults.standard.string(forKey: "route") }
    static var sheet: String? { UserDefaults.standard.string(forKey: "sheet") }
    static var sessionToken: String? { UserDefaults.standard.string(forKey: "session-token") }
}
#endif
