import Foundation

/// `passkeySummarySchema` on the server.
nonisolated struct Passkey: Decodable, Identifiable, Equatable, Sendable {
    let id: String
    let name: String
    let deviceType: String
    let backedUp: Bool
    let createdAt: String

    var created: Date? {
        (try? Date.ISO8601FormatStyle(includingFractionalSeconds: true).parse(createdAt))
            ?? (try? Date.ISO8601FormatStyle().parse(createdAt))
    }
}
