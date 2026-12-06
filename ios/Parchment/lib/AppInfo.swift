import Foundation

enum AppInfo {
    static let name = "Parchment Maps"
    static let nameShort = "Parchment"
    nonisolated static let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""

    /// Built-in servers, which can't be removed. The first is the default.
    #if DEBUG
    static let serverPresets: [ServerPreset] = [.development, .production]
    #else
    static let serverPresets: [ServerPreset] = [.production]
    #endif

    static let defaultServer = serverPresets[0]
}
