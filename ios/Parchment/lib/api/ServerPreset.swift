import Foundation

nonisolated enum ServerPreset {
    case production
    case development

    var url: URL {
        switch self {
        case .production: URL(string: "https://api.parchment.app")!
        case .development: URL(string: "http://localhost:5000")!
        }
    }
}
