import Foundation

/// `collections.service.ts` and `collection-envelope.ts` (owner paths): the collection endpoints, and the crypto
/// that names a private collection. Every call names the account's server.
struct CollectionsService {
    var api: ApiClient = .shared

    /// Owned rows, stamped `owner`, then the ones shared with the user; an older server without the shared list
    /// counts as none shared.
    func list(server: URL) async throws -> [Collection] {
        async let shared: [JSONValue]? = try? api.get("library/collections/shared-with-me", server: server)
        let owned: [JSONValue] = try await api.get("library/collections", server: server)
        let mine = owned.compactMap(Collection.init).map { collection in
            var collection = collection
            collection.row["role"] = .string("owner")
            return collection
        }
        return mine + (await shared ?? []).compactMap(Collection.init)
    }

    /// The collection with its role and its shareable places; nil when it's gone.
    func fetch(_ id: String, server: URL) async throws -> (Collection, [Bookmark])? {
        do {
            let json: JSONValue = try await api.get("library/collections/\(id)", server: server)
            guard var collection = Collection(json: json) else { return nil }
            let bookmarks = (json["bookmarks"]?.arrayValue ?? []).compactMap(Bookmark.init)
            collection.row["bookmarks"] = nil
            return (collection, bookmarks)
        } catch ApiError.status(404, _) {
            return nil
        }
    }

    /// A shareable collection sends its plain text; a private one mints its id with none, then seals its metadata
    /// under the version 1 key.
    func create(_ metadata: CollectionMetadata, scheme: CollectionScheme, seed: Data?, userId: String, server: URL) async throws -> Collection {
        var body: [String: JSONValue] = ["scheme": .string(scheme.rawValue)]
        if scheme == .serverKey { body.merge(metadata.fields) { _, new in new } }
        let json: JSONValue = try await api.post("library/collections", body: JSONValue.object(body), server: server)
        guard var collection = Collection(json: json) else { throw ApiError.emptyResponse }
        guard scheme == .userE2ee else { return collection }
        guard let seed else { throw IdentityStore.Failure.noSeed }
        let envelope = try LibraryCrypto.sealCollectionMetadata(metadata.plaintext, source: .seed(seed), userId: userId, collectionId: collection.id)
        let updated: JSONValue = try await api.put("library/collections/\(collection.id)",
                                                   body: JSONValue.object(["metadataEncrypted": .string(envelope)]), server: server)
        collection = Collection(json: updated) ?? collection
        CollectionDisplay.stamp(&collection, with: metadata)
        return collection
    }

    /// Plain text for a shareable collection; a private one re-seals at its current key version, since the server
    /// refuses plain text for it.
    func update(_ collection: Collection, metadata: CollectionMetadata, seed: Data?, userId: String, server: URL) async throws -> Collection {
        var body: [String: JSONValue]
        if collection.isPrivate {
            guard let seed else { throw IdentityStore.Failure.noSeed }
            let envelope = try LibraryCrypto.sealCollectionMetadata(metadata.plaintext, source: .seed(seed), userId: userId,
                                                                    collectionId: collection.id, version: collection.metadataKeyVersion)
            body = ["metadataEncrypted": .string(envelope)]
        } else {
            body = metadata.fields
        }
        let json: JSONValue = try await api.put("library/collections/\(collection.id)", body: JSONValue.object(body), server: server)
        var updated = Collection(json: json) ?? collection
        updated.row["role"] = collection.row["role"]
        updated.row["archivedAt"] = collection.row["archivedAt"]
        if collection.isPrivate { CollectionDisplay.stamp(&updated, with: metadata) }
        return updated
    }

    func delete(_ id: String, server: URL) async throws {
        try await api.delete("library/collections/\(id)", server: server)
    }

    /// `PUT` or `DELETE …/archive`; the answer's `archivedAt`.
    func setArchived(_ id: String, _ archived: Bool, server: URL) async throws -> String? {
        let path = "library/collections/\(id)/archive"
        let response = archived ? try await api.put(path, body: JSONValue.object([:]), server: server) : try await api.delete(path, server: server)
        guard let data = response.data, let json = try? JSONValue(data: data) else { return archived ? ISODate.format(.now) : nil }
        return json["archivedAt"]?.stringValue
    }

    /// The private collection's places, opened with the key at its current version. A point that won't open is skipped.
    func points(of collection: Collection, seed: Data, server: URL) async throws -> [DecryptedPoint] {
        struct Response: Decodable { var points: [Row] }
        struct Row: Decodable { var id, collectionId, userId, encryptedData: String; var createdAt, updatedAt: String? }
        let response: Response = try await api.get("library/collections/\(collection.id)/encrypted-points", server: server)
        let owner = collection.userId ?? ""
        return response.points.compactMap { row in
            guard let point = try? LibraryCrypto.openPoint(row.encryptedData, pointId: row.id, source: .seed(seed), ownerUserId: owner,
                                                           collectionId: collection.id, version: collection.metadataKeyVersion)
            else { return nil }
            return DecryptedPoint(id: row.id, collectionId: collection.id, point: point, createdAt: row.createdAt ?? "", updatedAt: row.updatedAt ?? "")
        }
    }

    func addPoint(_ point: CollectionPoint, id: String, to collection: Collection, seed: Data, server: URL) async throws {
        let envelope = try LibraryCrypto.sealPoint(point, pointId: id, source: .seed(seed), ownerUserId: collection.userId ?? "",
                                                   collectionId: collection.id, version: collection.metadataKeyVersion)
        try await api.post("library/collections/\(collection.id)/encrypted-points",
                           body: ["id": id, "encryptedData": envelope, "nonce": ""], server: server)
    }

    func removePoint(_ pointId: String, from collectionId: String, server: URL) async throws {
        try await api.delete("library/collections/\(collectionId)/encrypted-points/\(pointId)", server: server)
    }

    // MARK: hydrating

    enum Hydrated {
        case opened(Collection)
        /// A legacy shareable collection that still carries an envelope: send its metadata as plain text.
        case moveToCleartext(Collection, CollectionMetadata)
    }

    /// Opens a collection's sealed metadata (`hydrateDecryptedMetadata`). Until 13g, a private collection shared
    /// with the user has no key and stays locked.
    static func hydrate(_ collection: Collection, seed: Data?, userId: String) -> Hydrated {
        var collection = collection
        collection.locked = false
        guard let envelope = collection.metadataEncrypted else { return .opened(collection) }
        guard collection.isMine, let seed,
              let json = try? LibraryCrypto.openCollectionMetadata(envelope, source: .seed(seed), userId: collection.userId ?? userId,
                                                                   collectionId: collection.id, version: collection.metadataKeyVersion)
        else {
            collection.locked = collection.isPrivate
            return .opened(collection)
        }
        let metadata = CollectionMetadata(json: json)
        CollectionDisplay.stamp(&collection, with: metadata)
        if !collection.isPrivate { return .moveToCleartext(collection, metadata) }
        return .opened(collection)
    }

    func moveMetadataToCleartext(_ id: String, _ metadata: CollectionMetadata, server: URL) async {
        var body = metadata.fields
        body["name"] = .string(metadata.name ?? "")
        _ = try? await api.put("library/collections/\(id)", body: JSONValue.object(body), server: server)
    }

    /// The server can't name the first collection in the user's language, so the app does (`nameStarterCollection`).
    static func isUnnamedStarter(_ collection: Collection) -> Bool {
        collection.isMine && !collection.isPrivate && collection.name?.nilIfEmpty == nil && collection.metadataEncrypted == nil
    }

    static var starterMetadata: CollectionMetadata {
        CollectionMetadata(name: String(localized: "library.entities.collections.starterName"), icon: "Bookmark", iconColor: "cobalt")
    }

    func nameStarter(_ collection: Collection, server: URL) async -> Collection? {
        let metadata = Self.starterMetadata
        guard (try? await api.put("library/collections/\(collection.id)", body: JSONValue.object(metadata.fields), server: server)) != nil
        else { return nil }
        var named = collection
        CollectionDisplay.stamp(&named, with: metadata)
        return named
    }
}
