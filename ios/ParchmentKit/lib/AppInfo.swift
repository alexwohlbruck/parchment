#if os(watchOS)
import WatchKit
#else
import UIKit
#endif

public enum AppInfo {
    public static let name = "Parchment Maps"
    public static let nameShort = "Parchment"
    public nonisolated static let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""

    /// `Parchment/<version> (iOS <os version>; <model>)`, which the web names "iOS · Parchment"; `watchOS` on the watch.
    #if os(watchOS)
    public static let userAgent = "\(nameShort)/\(version) (watchOS \(WKInterfaceDevice.current().systemVersion); \(modelIdentifier))"
    #else
    public static let userAgent = "\(nameShort)/\(version) (iOS \(UIDevice.current.systemVersion); \(modelIdentifier))"
    #endif

    /// The hardware model, e.g. `iPhone17,1`; the simulator reports the device it stands in for.
    public static var modelIdentifier: String {
        if let simulated = ProcessInfo.processInfo.environment["SIMULATOR_MODEL_IDENTIFIER"] { return simulated }
        var system = utsname()
        uname(&system)
        return withUnsafeBytes(of: &system.machine) { String(decoding: $0.prefix { $0 != 0 }, as: UTF8.self) }
    }

    /// Built-in servers, which can't be removed. The first is the default.
    #if DEBUG
    public static let serverPresets: [ServerPreset] = [.development, .production]
    #else
    public static let serverPresets: [ServerPreset] = [.production]
    #endif

    public static let defaultServer = serverPresets[0]
}
