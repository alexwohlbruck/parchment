import Foundation

/// `Friendship` from `friends.service.ts`: one accepted friend and the keys their server last published.
nonisolated struct Friendship: Codable, Identifiable, Equatable, Sendable {
    var id: String
    var friendHandle: String
    var friendSigningKey: String?
    var friendEncryptionKey: String?
    var friendName: String?
    var friendPicture: String?

    /// Their own name, or the alias part of their handle (`friendDisplayName`).
    var displayName: String { friendName?.nilIfEmpty ?? Handle.alias(of: friendHandle) }

    /// Pictures may be stored relative to the friend's server.
    func pictureURL(server: URL?) -> URL? {
        friendPicture?.nilIfEmpty.flatMap { URL(string: $0, relativeTo: server)?.absoluteURL }
    }

    /// `nameInitials`: the first letter of two words, or the first two letters.
    var initials: String { Self.initials(displayName) }

    static func initials(_ name: String) -> String {
        let words = name.split(whereSeparator: \.isWhitespace)
        guard let first = words.first else { return "?" }
        if words.count >= 2, let a = first.first, let b = words[1].first { return String([a, b]).uppercased() }
        return String(first.prefix(2)).uppercased()
    }
}
