import Foundation

/// The server's ISO 8601 dates, with or without fractional seconds.
nonisolated enum ISODate {
    static func parse(_ text: String) -> Date? {
        (try? Date.ISO8601FormatStyle(includingFractionalSeconds: true).parse(text))
            ?? (try? Date.ISO8601FormatStyle().parse(text))
    }
}
