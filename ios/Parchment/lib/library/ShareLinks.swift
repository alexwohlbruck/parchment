import Foundation
import ParchmentKit

/// The share sheet's friend search, and the public link shapes (`buildPublicLinkUrl`, `canvasShareUrl`, routes' `/r/`).
nonisolated enum ShareSearch {
    /// Friends not already shared with whose handle or name holds the query; the web matches the handle only.
    static func matches(_ friends: [Friendship], query: String, excluding handles: [String]) -> [Friendship] {
        let taken = Set(handles.map(Handle.canonical))
        let needle = query.trimmingCharacters(in: .whitespaces).lowercased()
        return friends.filter { friend in
            guard !taken.contains(Handle.canonical(friend.friendHandle)) else { return false }
            return needle.isEmpty || friend.friendHandle.lowercased().contains(needle) || (friend.friendName?.lowercased().contains(needle) ?? false)
        }
    }
}

nonisolated enum PublicLinks {
    enum Kind: String {
        case collection = "shared", route = "r", canvas = "c"
    }

    static func url(_ kind: Kind, token: String, origin: URL) -> URL {
        let base = origin.absoluteString.hasSuffix("/") ? String(origin.absoluteString.dropLast()) : origin.absoluteString
        return URL(string: "\(base)/\(kind.rawValue)/\(token)")!
    }

    /// The path of a universal link the app claims: `/shared/` or `/r/` on a known web origin. Canvas links stay in the
    /// browser until the canvas editor ships.
    static func claimedPath(_ url: URL) -> String? {
        guard url.scheme == "https", let host = url.host(), ServerPreset.allCases.contains(where: { $0.webOrigin.host() == host }) else { return nil }
        let parts = url.path().split(separator: "/")
        guard parts.count == 2, [Kind.collection.rawValue, Kind.route.rawValue].contains(String(parts[0])) else { return nil }
        return url.path()
    }

    /// The server a public link's data lives on: Production for its web origin, the selected server for its own
    /// (a `--url` launch); nil for any other domain, which the app doesn't claim.
    static func server(forWebOrigin host: String?, selected: URL) -> URL? {
        guard let host else { return selected }
        return ServerPreset.allCases.first { $0.webOrigin.host() == host }?.url
    }
}
