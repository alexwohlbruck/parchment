import Foundation
import ParchmentKit

/// The list, create, rename, archive and delete paths of the web's `canvases.service.ts`.
struct CanvasesService {
    var api: ApiClient = .shared

    func list(server: URL) async throws -> [SavedCanvas] {
        let rows: [JSONValue] = try await api.get("library/canvases", server: server)
        return rows.compactMap(SavedCanvas.init)
    }

    /// `replayCreate`: mints the row, then fills it with its metadata and `body`. A private canvas needs `seed`, which
    /// the caller checks before anything is sent so no unnamed row is left behind.
    func create(_ metadata: CanvasMetadata, scheme: CollectionScheme, body: [String: JSONValue] = CanvasEnvelope.emptyBody,
                seed: Data?, userId: String, server: URL) async throws -> SavedCanvas {
        let minted: JSONValue = try await api.post("library/canvases", body: JSONValue.object(["scheme": .string(scheme.rawValue)]), server: server)
        guard let created = SavedCanvas(json: minted) else { throw ApiError.emptyResponse }
        var fields = try metadataFields(metadata, id: created.id, seed: seed, userId: userId)
        if let seed {
            fields["bodyEncrypted"] = .string(try LibraryCrypto.sealRecord(.canvasBody, plaintext: JSONText.string(.object(body)), seed: seed,
                                                                           userId: userId, id: created.id))
            fields["body"] = .null
        } else {
            fields["body"] = .object(body)
            fields["bodyEncrypted"] = .null
        }
        let json: JSONValue = try await api.put("library/canvases/\(created.id)", body: JSONValue.object(fields), server: server)
        var filled = SavedCanvas(json: json) ?? created
        filled.row["scheme"] = .string(scheme.rawValue)
        filled.row["body"] = seed == nil ? .object(body) : .null
        filled.row["bodyEncrypted"] = fields["bodyEncrypted"]
        return filled
    }

    /// The metadata for its scheme; the answer is a summary without the body, so the one held is kept.
    func rename(_ canvas: SavedCanvas, _ metadata: CanvasMetadata, seed: Data?, userId: String, server: URL) async throws -> SavedCanvas {
        let fields = try metadataFields(metadata, id: canvas.id, seed: canvas.isPrivate ? seed : nil, userId: userId)
        let json: JSONValue = try await api.put("library/canvases/\(canvas.id)", body: JSONValue.object(fields), server: server)
        var renamed = canvas
        for (key, value) in json.objectValue ?? [:] where key != "body" && key != "bodyEncrypted" { renamed.row[key] = value }
        return renamed
    }

    func delete(_ id: String, server: URL) async throws {
        try await api.delete("library/canvases/\(id)", server: server)
    }

    func setArchived(_ id: String, _ archived: Bool, server: URL) async throws -> String? {
        try await LibraryArchive.set("library/canvases/\(id)/archive", archived, api: api, server: server)
    }

    /// The full canvas with its body, which the list leaves out.
    func fetch(_ id: String, server: URL) async throws -> SavedCanvas? {
        let json: JSONValue = try await api.get("library/canvases/\(id)", server: server)
        return SavedCanvas(json: json)
    }

    /// `saveBody`: a private body sealed with the canvas body key, a shareable one in plain text. The answer is a
    /// summary without the body.
    func saveBody(id: String, body: [String: JSONValue], isPrivate: Bool, seed: Data?, userId: String, server: URL) async throws {
        let fields: [String: JSONValue]
        if isPrivate {
            guard let seed else { throw IdentityStore.Failure.noSeed }
            let sealed = try LibraryCrypto.sealRecord(.canvasBody, plaintext: JSONText.string(.object(body)), seed: seed, userId: userId, id: id)
            fields = ["bodyEncrypted": .string(sealed), "body": .null]
        } else {
            fields = ["body": .object(body), "bodyEncrypted": .null]
        }
        let _: JSONValue = try await api.put("library/canvases/\(id)", body: JSONValue.object(fields), server: server)
    }

    /// `changeScheme`: the whole record re-packaged in the target scheme, swapped in by the server at once.
    func changeScheme(_ canvas: SavedCanvas, to scheme: CollectionScheme, seed: Data?, userId: String, server: URL) async throws -> SavedCanvas {
        var fields = try metadataFields(canvas.metadata, id: canvas.id, seed: scheme == .userE2ee ? seed : nil, userId: userId)
        fields["targetScheme"] = .string(scheme.rawValue)
        if scheme == .userE2ee {
            guard let seed else { throw IdentityStore.Failure.noSeed }
            fields["bodyEncrypted"] = .string(try LibraryCrypto.sealRecord(.canvasBody, plaintext: JSONText.string(.object(canvas.body)), seed: seed,
                                                                           userId: userId, id: canvas.id))
            fields["body"] = .null
        } else {
            fields["body"] = .object(canvas.body)
            fields["bodyEncrypted"] = .null
        }
        let json: JSONValue = try await api.post("library/canvases/\(canvas.id)/change-scheme", body: JSONValue.object(fields), server: server)
        guard let changed = SavedCanvas(json: json) else { throw ApiError.emptyResponse }
        return changed
    }

    func createPublicLink(_ id: String, server: URL) async throws -> String {
        let link: PublicLink = try await api.post("library/canvases/\(id)/public-link", server: server)
        return link.publicToken
    }

    func revokePublicLink(_ id: String, server: URL) async throws {
        try await api.delete("library/canvases/\(id)/public-link", server: server)
    }

    /// Shareable sends plain text and no envelope; private only the envelope, clearing the plain fields.
    private func metadataFields(_ metadata: CanvasMetadata, id: String, seed: Data?, userId: String) throws -> [String: JSONValue] {
        if let seed {
            return [
                "metadataEncrypted": .string(try LibraryCrypto.sealRecord(.canvasMetadata, plaintext: metadata.plaintext, seed: seed, userId: userId, id: id)),
                "name": .null, "description": .null, "icon": .null, "iconColor": .null,
            ]
        }
        return [
            "name": .string(metadata.name ?? ""), "description": metadata.description?.nilIfEmpty.map(JSONValue.string) ?? .null,
            "icon": metadata.icon.map(JSONValue.string) ?? .null, "iconColor": metadata.iconColor.map(JSONValue.string) ?? .null,
            "metadataEncrypted": .null,
        ]
    }
}
