import Foundation
import ParchmentKit

/// Fills the server placeholders in an overlay's configuration, as the server's `resolveProxyUrls` does.
nonisolated enum OverlayPlaceholders {
    static func resolve(_ value: JSONValue, server: URL, now: Date = .now) -> JSONValue {
        let base = server.absoluteString.hasSuffix("/") ? String(server.absoluteString.dropLast()) : server.absoluteString
        let yesterday = yesterdayString(now)
        func fill(_ value: JSONValue) -> JSONValue {
            switch value {
            case .string(let string):
                .string(string
                    .replacingOccurrences(of: "{PROXY_URL}", with: "\(base)/proxy")
                    .replacingOccurrences(of: "{SERVER_URL}", with: base)
                    .replacingOccurrences(of: "{YESTERDAY}", with: yesterday))
            case .array(let items): .array(items.map(fill))
            case .object(let object): .object(object.mapValues(fill))
            case .number, .bool, .null: value
            }
        }
        return fill(value)
    }

    /// The UTC date a day ago, as `YYYY-MM-DD`.
    static func yesterdayString(_ now: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "UTC")
        formatter.dateFormat = "yyyy-MM-dd"
        return formatter.string(from: now.addingTimeInterval(-86_400))
    }
}
