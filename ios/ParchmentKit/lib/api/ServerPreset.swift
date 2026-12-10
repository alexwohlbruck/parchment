import Foundation

public nonisolated enum ServerPreset: CaseIterable {
    case production
    case development

    public var url: URL {
        switch self {
        case .production: URL(string: "https://api.parchment.app")!
        case .development: URL(string: "http://localhost:5000")!
        }
    }

    /// Where the web app, and the map styles, fonts and globe it serves, live.
    public var webOrigin: URL {
        switch self {
        case .production: URL(string: "https://map.parchment.app")!
        case .development: URL(string: "http://localhost:5173")!
        }
    }

    /// A custom server's map assets come from production's web origin.
    public static func webOrigin(for server: URL) -> URL {
        (allCases.first { $0.url == server } ?? .production).webOrigin
    }
}
