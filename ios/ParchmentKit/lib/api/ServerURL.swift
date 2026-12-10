import Foundation

public enum ServerURLError: Error, Equatable {
    case invalid
    case unsupportedProtocol

    public var message: LocalizedStringResource {
        switch self {
        case .invalid: "auth.server.invalidUrl"
        case .unsupportedProtocol: "auth.server.invalidProtocol"
        }
    }
}

public enum ServerURL {
    /// The address field's placeholder: the server's name inside the dev Docker network.
    public static let example = "http://parchment-server:5000"

    /// A server address as typed, or nil when it isn't an http(s) URL with a host.
    public nonisolated static func parse(_ text: String) -> URL? {
        try? validate(text).get()
    }

    public nonisolated static func validate(_ text: String) -> Result<URL, ServerURLError> {
        var trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        while trimmed.hasSuffix("/") { trimmed.removeLast() }
        guard let components = URLComponents(string: trimmed), let scheme = components.scheme?.lowercased() else {
            return .failure(.invalid)
        }
        guard ["http", "https"].contains(scheme) else { return .failure(.unsupportedProtocol) }
        guard let host = components.host, !host.isEmpty, let url = components.url else {
            return .failure(.invalid)
        }
        return .success(url)
    }

    /// The address without its scheme, for labels.
    public nonisolated static func display(_ url: URL) -> String {
        let host = url.host() ?? url.absoluteString
        let port = url.port.map { ":\($0)" } ?? ""
        return host + port + (url.path() == "/" ? "" : url.path())
    }
}
