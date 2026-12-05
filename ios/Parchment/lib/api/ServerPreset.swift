import Foundation

enum ServerPreset: String, CaseIterable, Identifiable {
    case production
    case development

    var id: Self { self }

    var label: String {
        switch self {
        case .production: "Production"
        case .development: "Development"
        }
    }

    var url: URL {
        switch self {
        case .production: URL(string: "https://api.parchment.app")!
        case .development: URL(string: "http://localhost:5000")!
        }
    }

    init?(url: URL) {
        guard let preset = Self.allCases.first(where: { $0.url == url }) else { return nil }
        self = preset
    }
}
