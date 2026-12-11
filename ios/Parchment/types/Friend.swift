import Foundation
import ParchmentKit

/// `Friendship` from `friends.service.ts`: one accepted friend and the keys their server last published.
nonisolated struct Friendship: Codable, Identifiable, Equatable, Sendable {
    var id: String
    var userId: String?
    var friendHandle: String
    var friendSigningKey: String?
    var friendEncryptionKey: String?
    var friendName: String?
    var friendPicture: String?
    var status: String?
    var establishedAt: String?
    var createdAt: String?
    /// They let friends check only on request (20h-d), and share with the user.
    var locationOnRequest: Bool?

    var isOnRequest: Bool { locationOnRequest == true }

    /// Their own name, or the alias part of their handle (`friendDisplayName`).
    var displayName: String { friendName?.nilIfEmpty ?? Handle.alias(of: friendHandle) }

    /// Pictures may be stored relative to the friend's server.
    func pictureURL(server: URL?) -> URL? {
        friendPicture?.nilIfEmpty.flatMap { URL(string: $0, relativeTo: server)?.absoluteURL }
    }

    /// `nameInitials`: the first letter of two words, or the first two letters.
    var initials: String { Self.initials(displayName) }

    var keysFingerprint: String? {
        guard let friendSigningKey, let friendEncryptionKey else { return nil }
        return "\(friendSigningKey)|\(friendEncryptionKey)"
    }

    /// `cacheableFriend`: offline, keys come only from the pin store.
    var cacheable: Friendship {
        var copy = self
        copy.friendSigningKey = nil
        copy.friendEncryptionKey = nil
        return copy
    }

    static func initials(_ name: String) -> String {
        let words = name.split(whereSeparator: \.isWhitespace)
        guard let first = words.first else { return "?" }
        if words.count >= 2, let a = first.first, let b = words[1].first { return String([a, b]).uppercased() }
        return String(first.prefix(2)).uppercased()
    }
}

/// `FriendInvitation` from `friends.service.ts`.
nonisolated struct FriendInvitation: Codable, Identifiable, Equatable, Sendable {
    enum Direction: String, Codable, Sendable { case incoming, outgoing }

    var id: String
    var fromHandle: String
    var toHandle: String
    var direction: Direction
    var status: String?
    var createdAt: String?
    var expiresAt: String?

    /// The other person: who sent it, or who it went to.
    var otherHandle: String { direction == .incoming ? fromHandle : toHandle }
}

/// `GET /friends/resolve/:handle`.
nonisolated struct RemoteUserInfo: Codable, Equatable, Sendable {
    var handle: String
    var signingKey: String
    var encryptionKey: String
    var name: String?
    var picture: String?
}
