import Foundation
import ParchmentKit

/// The read, archive, delete and link paths of the web's `routes.service.ts`. Every call names the account's server.
struct RoutesService {
    var api: ApiClient = .shared

    func list(server: URL) async throws -> [SavedRoute] {
        let rows: [JSONValue] = try await api.get("library/routes", server: server)
        return rows.compactMap(SavedRoute.init)
    }

    /// Nil when the server says it's gone.
    func fetch(_ id: String, server: URL) async throws -> SavedRoute? {
        do {
            let json: JSONValue = try await api.get("library/routes/\(id)", server: server)
            return SavedRoute(json: json)
        } catch ApiError.status(let status, _) where status == 404 || status == 403 {
            return nil
        }
    }

    func delete(_ id: String, server: URL) async throws {
        try await api.delete("library/routes/\(id)", server: server)
    }

    /// `replayCreate`: mints the row for its id, then fills it with the sealed metadata and the content.
    func create(mode: String, scheme: CollectionScheme, metadata: CollectionMetadata, body: JSONValue, seed: Data, userId: String,
                server: URL) async throws -> SavedRoute {
        let minted: JSONValue = try await api.post("library/routes", body: JSONValue.object([
            "mode": .string(mode), "scheme": .string(scheme.rawValue), "isPublic": .bool(false),
        ]), server: server)
        guard let route = SavedRoute(json: minted) else { throw ApiError.emptyResponse }
        return try await update(route.id, mode: mode, scheme: scheme, metadata: metadata, body: body, seed: seed, userId: userId, server: server)
    }

    /// `replayUpdate` with every field: the metadata re-sealed and the content in the route's scheme.
    func update(_ id: String, mode: String, scheme: CollectionScheme, metadata: CollectionMetadata, body: JSONValue, seed: Data,
                userId: String, server: URL) async throws -> SavedRoute {
        var fields = try Self.content(body, scheme: scheme, seed: seed, userId: userId, id: id)
        fields["mode"] = .string(mode)
        fields["metadataEncrypted"] = .string(try LibraryCrypto.sealRecord(.routeMetadata, plaintext: metadata.plaintext, seed: seed,
                                                                           userId: userId, id: id))
        let json: JSONValue = try await api.put("library/routes/\(id)", body: JSONValue.object(fields), server: server)
        guard var route = SavedRoute(json: json) else { throw ApiError.emptyResponse }
        route.metadata = metadata
        if scheme == .userE2ee { route.openedBody = body.objectValue }
        return route
    }

    /// `buildContentPayload`: a shareable route's body and stat columns in the clear, a private one's sealed with the
    /// columns nulled.
    static func content(_ body: JSONValue, scheme: CollectionScheme, seed: Data, userId: String, id: String) throws -> [String: JSONValue] {
        if scheme == .userE2ee {
            let sealed = try LibraryCrypto.sealRecord(.routeBody, plaintext: JSONText.string(body), seed: seed, userId: userId, id: id)
            return ["bodyEncrypted": .string(sealed), "body": .null, "distance": .null, "duration": .null,
                    "elevationGain": .null, "elevationLoss": .null]
        }
        let stats = body["stats"]
        return ["body": body, "distance": stats?["distance"] ?? .null, "duration": stats?["duration"] ?? .null,
                "elevationGain": stats?["elevationGain"] ?? .null, "elevationLoss": stats?["elevationLoss"] ?? .null]
    }

    func setArchived(_ id: String, _ archived: Bool, server: URL) async throws -> String? {
        try await LibraryArchive.set("library/routes/\(id)/archive", archived, api: api, server: server)
    }

    /// Idempotent: an existing link comes back unchanged. 400 for a private route.
    func createShareLink(_ id: String, server: URL) async throws -> String {
        let link: PublicLink = try await api.post("library/routes/\(id)/public-link", server: server)
        return link.publicToken
    }

    func revokeShareLink(_ id: String, server: URL) async throws {
        try await api.delete("library/routes/\(id)/public-link", server: server)
    }
}

/// The trip endpoints of the web's `saved-trips.service.ts`. Trips are always end-to-end encrypted.
struct SavedTripsService {
    var api: ApiClient = .shared

    /// Newest first, as the server returns them.
    func list(server: URL) async throws -> [SavedTrip] {
        let rows: [JSONValue] = try await api.get("library/trips", server: server)
        return rows.compactMap(SavedTrip.init)
    }

    /// Re-seals the name; the answer keeps the body already opened.
    func rename(_ trip: SavedTrip, to name: String, seed: Data, userId: String, server: URL) async throws -> SavedTrip {
        let sealed = try LibraryCrypto.sealRecord(.tripMetadata, plaintext: JSONText.object([("name", .string(name))]), seed: seed,
                                                  userId: userId, id: trip.id)
        let json: JSONValue = try await api.put("library/trips/\(trip.id)", body: JSONValue.object(["metadataEncrypted": .string(sealed)]),
                                                server: server)
        var renamed = SavedTrip(json: json) ?? trip
        renamed.row["archivedAt"] = trip.row["archivedAt"]
        renamed.name = name
        renamed.body = trip.body
        return renamed
    }

    /// Mints a row and fills both envelopes (`replaySave`), as Undo of a delete does.
    func save(name: String?, body: SavedTripBody, seed: Data, userId: String, server: URL) async throws -> SavedTrip {
        let minted: JSONValue = try await api.post("library/trips", body: JSONValue.object([:]), server: server)
        guard let created = SavedTrip(json: minted) else { throw ApiError.emptyResponse }
        let metadata = JSONText.object([("name", name.map(JSONValue.string))])
        let fields: [String: JSONValue] = [
            "metadataEncrypted": .string(try LibraryCrypto.sealRecord(.tripMetadata, plaintext: metadata, seed: seed, userId: userId, id: created.id)),
            "bodyEncrypted": .string(try LibraryCrypto.sealRecord(.tripBody, plaintext: SavedTrips.bodyText(body), seed: seed,
                                                                  userId: userId, id: created.id)),
        ]
        let json: JSONValue = try await api.put("library/trips/\(created.id)", body: JSONValue.object(fields), server: server)
        var saved = SavedTrip(json: json) ?? created
        saved.name = name
        saved.body = body
        return saved
    }

    func delete(_ id: String, server: URL) async throws {
        try await api.delete("library/trips/\(id)", server: server)
    }

    func setArchived(_ id: String, _ archived: Bool, server: URL) async throws -> String? {
        try await LibraryArchive.set("library/trips/\(id)/archive", archived, api: api, server: server)
    }

    /// `openTrip`: either envelope failing leaves its field empty.
    nonisolated static func open(_ trip: SavedTrip, seed: Data?, userId: String) -> SavedTrip {
        var trip = trip
        trip.name = nil
        trip.body = nil
        guard let seed else { return trip }
        if let envelope = trip.metadataEncrypted {
            trip.name = (try? LibraryCrypto.openRecord(.tripMetadata, envelope: envelope, seed: seed, userId: userId, id: trip.id))?["name"]?.stringValue
        }
        if let envelope = trip.bodyEncrypted,
           let json = try? LibraryCrypto.openRecord(.tripBody, envelope: envelope, seed: seed, userId: userId, id: trip.id) {
            trip.body = SavedTrips.parseBody(json)
        }
        return trip
    }
}

/// `PUT` or `DELETE …/archive`, as every Library kind archives; the answer's `archivedAt`.
enum LibraryArchive {
    static func set(_ path: String, _ archived: Bool, api: ApiClient, server: URL) async throws -> String? {
        let response = archived ? try await api.put(path, body: JSONValue.object([:]), server: server) : try await api.delete(path, server: server)
        guard let data = response.data, let json = try? JSONValue(data: data) else { return archived ? ISODate.format(.now) : nil }
        return json["archivedAt"]?.stringValue
    }
}
