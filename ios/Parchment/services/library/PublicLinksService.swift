import Foundation

/// Opening a shared collection or route by token, which needs no account (`fetchPublicCollection`, `fetchPublicRoute`).
struct PublicLinksService {
    var api: ApiClient = .shared

    enum Fetched<Value> {
        case found(Value)
        /// Unknown, revoked, or the content went private.
        case gone
        case failed
    }

    struct SharedCollection {
        var collection: Collection
        var bookmarks: [Bookmark]
    }

    func collection(token: String, server: URL) async -> Fetched<SharedCollection> {
        await fetch("public/collections/\(token)", server: server) { json in
            guard let collection = json["collection"].flatMap(Collection.init) else { return nil }
            return SharedCollection(collection: collection, bookmarks: (json["bookmarks"]?.arrayValue ?? []).compactMap(Bookmark.init))
        }
    }

    func route(token: String, server: URL) async -> Fetched<SavedRoute> {
        await fetch("public/routes/\(token)", server: server) { $0["route"].flatMap(SavedRoute.init) }
    }

    private func fetch<Value>(_ path: String, server: URL, parse: (JSONValue) -> Value?) async -> Fetched<Value> {
        do {
            let json: JSONValue = try await api.getAnonymous(path, server: server)
            return parse(json).map(Fetched.found) ?? .gone
        } catch ApiError.status(404, _) {
            return .gone
        } catch {
            return .failed
        }
    }
}
