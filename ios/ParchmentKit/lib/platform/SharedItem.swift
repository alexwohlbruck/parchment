import Foundation

/// What another app shared, as the share extension reads it: a link to resolve, or text to show as it is.
public nonisolated enum SharedItem: Equatable, Sendable {
    case link(URL)
    case text(String)

    /// The first web link in plain text, else the text itself.
    public static func from(text: String) -> SharedItem? {
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        return firstLink(in: trimmed).map(SharedItem.link) ?? .text(trimmed)
    }

    /// Apple Maps shares a location as a vCard whose `URL` line carries the Maps link.
    public static func from(vCard: String) -> SharedItem? {
        let line = vCard.components(separatedBy: .newlines).first { $0.uppercased().hasPrefix("URL") || $0.uppercased().contains(".URL") }
        guard let line, let colon = line.firstIndex(of: ":") else { return nil }
        let value = String(line[line.index(after: colon)...]).replacingOccurrences(of: "\\:", with: ":")
            .replacingOccurrences(of: "\\,", with: ",").replacingOccurrences(of: "\\;", with: ";")
        return firstLink(in: value).map(SharedItem.link)
    }

    private static func firstLink(in text: String) -> URL? {
        let detector = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue)
        let match = detector?.firstMatch(in: text, range: NSRange(text.startIndex..., in: text))
        guard let url = match?.url, ["http", "https"].contains(url.scheme?.lowercased() ?? "") else { return nil }
        return url
    }
}
