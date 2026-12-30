import Foundation
import ParchmentKit

/// `lib/moderation/author-key.ts` and `report-target.ts`: who wrote a piece of content, and what a report about it
/// carries. Keys are `parchment:<handle>`, `osm:<uid>` or `<review source>:<author name>`.
nonisolated enum AuthorKey {
    static func parchment(_ handle: String) -> String { "parchment:\(handle.lowercased())" }
    static func osm(_ uid: Int) -> String { "osm:\(uid)" }

    static func review(_ review: AttributedValue<Review>) -> String? {
        guard let name = review.value.authorName?.trimmingCharacters(in: .whitespaces), !name.isEmpty else { return nil }
        return "\(review.sourceId):\(name)"
    }

    static func note(_ note: OsmNote) -> String? { note.comments.first?.uid.map(osm) }
}

nonisolated struct ReportTarget: Equatable, Sendable {
    enum ContentType: String, Encodable, Sendable { case review, note, askAnswer = "ask-answer", user }

    struct Context: Encodable, Equatable, Sendable {
        var text: String?
        var authorName: String?
        var placeId: String?
        var placeName: String?
        var url: String?
    }

    var contentType: ContentType
    var contentId: String
    var authorKey: String?
    var authorName: String?
    var context: Context

    /// `contentKey` in `author-key.ts`: how the server lists what this user reported.
    var contentKey: String { "\(contentType.rawValue):\(contentId)" }

    private static let textLimit = 2000

    static func review(_ review: AttributedValue<Review>, placeId: String?, placeName: String?) -> ReportTarget {
        ReportTarget(contentType: .review, contentId: "\(review.sourceId):\(review.value.id)",
                     authorKey: AuthorKey.review(review), authorName: review.value.authorName,
                     context: .init(text: String(review.value.text.prefix(textLimit)), authorName: review.value.authorName,
                                    placeId: placeId, placeName: placeName, url: review.value.url))
    }

    static func note(_ note: OsmNote) -> ReportTarget {
        let opening = note.comments.first
        return ReportTarget(contentType: .note, contentId: String(note.id), authorKey: AuthorKey.note(note),
                            authorName: opening?.user,
                            context: .init(text: opening?.text.map { String($0.prefix(textLimit)) }, authorName: opening?.user))
    }

    static func askAnswer(id: String, text: String, question: String?) -> ReportTarget {
        let body = question.map { "Q: \($0)\n\nA: \(text)" } ?? text
        return ReportTarget(contentType: .askAnswer, contentId: id, context: .init(text: String(body.prefix(textLimit))))
    }

    static func user(_ handle: String) -> ReportTarget {
        ReportTarget(contentType: .user, contentId: handle, authorKey: AuthorKey.parchment(handle), authorName: handle,
                     context: .init(authorName: handle))
    }
}

/// The reasons a report offers, with their `moderation.reasons.*` labels.
nonisolated enum ReportReason: String, CaseIterable, Encodable, Sendable {
    case spam, offensive, harassment, falseInfo = "false-info", other

    var labelKey: String {
        switch self {
        case .falseInfo: "moderation.reasons.falseInfo"
        default: "moderation.reasons.\(rawValue)"
        }
    }
}

/// `author-source.ts`: the service an author key names, for the second line of a blocked row.
nonisolated enum AuthorSource {
    static func name(_ authorKey: String) -> String {
        let namespace = authorKey.prefix { $0 != ":" }
        switch namespace {
        case "parchment": return "Parchment"
        case "osm": return "OpenStreetMap"
        case "mangrove": return "Mangrove"
        default: return namespace.prefix(1).uppercased() + namespace.dropFirst()
        }
    }
}
