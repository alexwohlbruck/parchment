import Foundation

/// The server's `OsmNote` (`types/osm-note.types.ts`).
nonisolated struct OsmNote: Codable, Hashable, Identifiable, Sendable {
    enum Status: String, Codable, Sendable { case open, closed }

    var id: Int
    var lat: Double
    var lng: Double
    var status: Status
    var comments: [OsmNoteComment]
    var createdAt: String
    var closedAt: String?
}

nonisolated struct OsmNoteComment: Codable, Hashable, Sendable {
    var date: String
    var uid: Int?
    var user: String?
    var action: String?
    var text: String?

    /// A resolve or reactivate with no words reads as a caption in the thread.
    var isBareAction: Bool {
        (action == "closed" || action == "reopened") && (text ?? "").isEmpty
    }

    /// OSM's `2026-12-08 16:30:18 UTC`.
    var parsedDate: Date? { OsmNoteComment.parse(date) }

    static func parse(_ text: String) -> Date? {
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.timeZone = TimeZone(identifier: "UTC")
        formatter.dateFormat = "yyyy-MM-dd HH:mm:ss 'UTC'"
        return formatter.date(from: text)
    }
}
