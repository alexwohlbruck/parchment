#if DEBUG
import Foundation

/// Launch arguments that open the app in a given state, for screenshots. Debug builds only.
enum LaunchOptions {
    /// A web path to open, e.g. `/place/node/1`.
    static var url: String? { UserDefaults.standard.string(forKey: "url") }
    static var route: String? { UserDefaults.standard.string(forKey: "route") }
    static var sheet: String? { UserDefaults.standard.string(forKey: "sheet") }
    static var sessionToken: String? { UserDefaults.standard.string(forKey: "session-token") }
    /// `lat,lng,zoom[,bearing,pitch]`.
    static var camera: MapCamera? { UserDefaults.standard.string(forKey: "camera").flatMap(MapCamera.init(argument:)) }
}
#endif
