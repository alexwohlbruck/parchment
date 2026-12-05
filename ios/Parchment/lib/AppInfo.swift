import Foundation

enum AppInfo {
    static let name = "Parchment Maps"
    static let nameShort = "Parchment"
    static let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? ""

    #if DEBUG
    static let defaultServer = ServerPreset.development
    #else
    static let defaultServer = ServerPreset.production
    #endif
}
