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
    /// Animates the pitch between 0 and 30 and back, to watch the plan view hand over to the perspective camera.
    static var pitchCycle: Bool { UserDefaults.standard.bool(forKey: "pitch-cycle") }
    /// `off` launches with 3D terrain off; `cycle` turns it off and on every 4 seconds.
    static var terrain: String? { UserDefaults.standard.string(forKey: "terrain") }
    /// `off` launches with 3D objects off; `cycle` turns them off and on every 4 seconds.
    static var objects: String? { UserDefaults.standard.string(forKey: "objects") }
}
#endif
