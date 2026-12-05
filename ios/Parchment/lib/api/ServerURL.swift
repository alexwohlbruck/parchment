import Foundation

enum ServerURL {
    /// A server address as typed, or nil when it isn't an http(s) URL with a host.
    nonisolated static func parse(_ text: String) -> URL? {
        var trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") { trimmed.removeLast() }
        guard
            let components = URLComponents(string: trimmed),
            let scheme = components.scheme?.lowercased(),
            ["http", "https"].contains(scheme),
            let host = components.host, !host.isEmpty
        else { return nil }
        return components.url
    }

    /// The address without its scheme, for labels.
    nonisolated static func display(_ url: URL) -> String {
        let host = url.host() ?? url.absoluteString
        let port = url.port.map { ":\($0)" } ?? ""
        return host + port + (url.path() == "/" ? "" : url.path())
    }
}
