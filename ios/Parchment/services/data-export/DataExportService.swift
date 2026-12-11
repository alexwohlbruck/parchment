import Foundation
import ParchmentKit

/// The web's `useDataExport` collectors: the user's data gathered module by module, decrypting on this device.
@MainActor
struct DataExportService {
    typealias Module = ExportFormat.Module
    typealias Issue = ExportDocuments.Issue

    struct Unavailable: Error {}

    var api: ApiClient = .shared
    var auth: AuthStore = .shared
    var identity: IdentityStore = .shared
    var collections: CollectionsStore = .shared
    var bookmarks: BookmarksStore = .shared
    var points: PrivatePointsStore = .shared
    var canvases: CanvasesStore = .shared
    var routes: RoutesStore = .shared
    var recents: RecentsStore = .shared

    /// Each module's document data, the modules that failed, and what this device couldn't open.
    struct Result {
        var data: [Module: JSONValue]
        var failed: [Module]
        var issues: [Issue]
    }

    func collect(_ modules: [Module]) async -> Result {
        guard let userId = auth.me?.id else { return Result(data: [:], failed: modules, issues: []) }
        var data: [Module: JSONValue] = [:], failed: [Module] = [], issues: [Issue] = []
        for module in modules {
            do {
                data[module] = try await collect(module, userId: userId) { issues.append($0) }
            } catch {
                failed.append(module)
            }
        }
        return Result(data: data, failed: failed, issues: issues)
    }

    private func collect(_ module: Module, userId: String, report: (Issue) -> Void) async throws -> JSONValue {
        switch module {
        case .library: try await library(userId, report)
        case .routes: try await savedRoutes(userId, report)
        case .vehicles: try await field("vehicles", of: api.get("vehicles/"))
        case .preferences: try await preferences()
        case .history: try await history()
        case .friends: try await friends()
        case .integrations: try await integrations(userId)
        case .osmEdits: try await field("edits", of: api.get("osm/edits/history"))
        case .account: try account()
        }
    }

    private func field(_ key: String, of response: JSONValue) throws -> JSONValue {
        guard let value = response[key] else { throw Unavailable() }
        return [key: value]
    }

    /// Reports what this device can't decrypt and says whether the record can be exported.
    private func readable(_ kind: Issue.Kind, id: String, locked: Bool, metadataEncrypted: String?, name: String?,
                          _ report: (Issue) -> Void) -> Bool {
        if locked || ExportDocuments.isNameLocked(metadataEncrypted: metadataEncrypted, name: name) {
            report(Issue(kind: kind, id: id, reason: locked ? .locked : .nameLocked))
        }
        return !locked
    }

    private func library(_ userId: String, _ report: (Issue) -> Void) async throws -> JSONValue {
        async let refreshedCollections: Void = collections.refresh()
        async let refreshedBookmarks: Void = bookmarks.refresh()
        async let refreshedCanvases: Void = canvases.refresh()
        _ = await (refreshedCollections, refreshedBookmarks, refreshedCanvases)
        guard collections.hasFetched, bookmarks.hasLoaded, canvases.hasFetched else { throw Unavailable() }

        var exported: [JSONValue] = []
        for collection in collections.collections where collection.userId == userId {
            guard readable(.collection, id: collection.id, locked: collection.locked, metadataEncrypted: collection.metadataEncrypted,
                           name: collection.name, report)
            else { continue }
            if collection.isPrivate { await points.load(collection) }
            exported.append(ExportDocuments.collection(collection, points: points.points[collection.id]))
        }
        let collectionIds = Set(exported.compactMap { $0["id"]?.stringValue })

        var exportedCanvases: [JSONValue] = []
        for summary in canvases.canvases where summary.row["userId"]?.stringValue == userId {
            let canvas = (try? await canvases.loadFull(summary.id)) ?? summary
            let body = canvas.opened?.body ?? canvas.row["body"]?.objectValue
            let locked = canvas.undecryptable || (canvas.isPrivate && canvas.opened == nil)
            guard readable(.canvas, id: canvas.id, locked: locked, metadataEncrypted: canvas.metadataEncrypted,
                           name: canvas.metadata.name, report)
            else { continue }
            exportedCanvases.append(ExportDocuments.canvas(canvas, body: body))
        }

        return [
            "collections": .array(exported),
            "bookmarks": .array(bookmarks.bookmarks.filter { $0.row["userId"]?.stringValue == userId }
                .map { ExportDocuments.bookmark($0, keeping: collectionIds) }),
            "canvases": .array(exportedCanvases),
        ]
    }

    private func savedRoutes(_ userId: String, _ report: (Issue) -> Void) async throws -> JSONValue {
        await routes.refresh()
        guard routes.hasFetched else { throw Unavailable() }
        let exported = routes.routes.filter { $0.row["userId"]?.stringValue == userId }.compactMap { route -> JSONValue? in
            let body = route.body
            guard readable(.route, id: route.id, locked: body == nil, metadataEncrypted: route.metadataEncrypted,
                           name: route.name ?? (route.isPrivate ? nil : route.row["name"]?.stringValue), report),
                  let body
            else { return nil }
            return ExportDocuments.route(route, body: body)
        }
        return ["routes": .array(exported)]
    }

    private func preferences() async throws -> JSONValue {
        guard let preferences = await PreferencesService(api: api).fetch() else { throw Unavailable() }
        return preferences
    }

    private func history() async throws -> JSONValue {
        await recents.hydrate()
        return ["searches": .array(recents.searches.entries.map { .object($0.row) }), "places": .array(recents.places.entries.map { .object($0.row) })]
    }

    private func friends() async throws -> JSONValue {
        async let friendsResponse: JSONValue = api.get("friends")
        async let invitationsResponse: JSONValue = api.get("friends/invitations")
        let canShareLocation = auth.permissions.isEmpty || auth.hasPermission(.only(.locationSharing))
        let shares = canShareLocation ? try await LocationShareService(api: api).configs() : []
        let friends = try await friendsResponse["friends"]?.arrayValue ?? []
        let invitations = try await invitationsResponse["invitations"]?.arrayValue ?? []
        let pick = { (row: JSONValue, keys: [String]) in JSONValue.object(Dictionary(uniqueKeysWithValues: keys.map { ($0, row[$0] ?? .null) })) }
        return [
            "friends": .array(friends.map { f in
                ["handle": f["friendHandle"] ?? .null, "name": f["friendName"] ?? .null, "picture": f["friendPicture"] ?? .null,
                 "establishedAt": f["establishedAt"] ?? .null, "createdAt": f["createdAt"] ?? .null]
            }),
            "invitations": .array(invitations.map { pick($0, ["fromHandle", "toHandle", "direction", "status", "createdAt", "expiresAt"]) }),
            "locationSharing": .array(shares.map { share in
                ["friendHandle": .string(share.friendHandle), "enabled": .bool(share.enabled),
                 "expiresAt": share.expiresAt.map(JSONValue.string) ?? .null]
            }),
        ]
    }

    private func integrations(_ userId: String) async throws -> JSONValue {
        let records: [ConfiguredIntegration] = try await api.get("integrations/configured")
        let seed = identity.readableSeed
        return ["integrations": .array(records.filter { $0.userId == userId }.map { record in
            ExportDocuments.integration(record, config: record.encryptedConfig.map { envelope in
                seed.flatMap { IntegrationConfigEnvelope.open(envelope, integrationId: record.integrationId, seed: $0, userId: userId) } ?? [:]
            })
        })]
    }

    private func account() throws -> JSONValue {
        guard let me = auth.me else { throw Unavailable() }
        return ExportDocuments.account(me)
    }

    /// How many of the user's records in each module need their key to read.
    func privateCounts() async -> [Module: Int] {
        guard let userId = auth.me?.id else { return [:] }
        let records: [ConfiguredIntegration]? = try? await api.get("integrations/configured")
        let count = { (rows: [[String: JSONValue]]) in
            rows.filter { $0["userId"]?.stringValue == userId
                && ExportDocuments.isPrivate(scheme: $0["scheme"]?.stringValue, metadataEncrypted: $0["metadataEncrypted"]?.stringValue) }.count
        }
        return [
            .library: count(collections.collections.map(\.row)) + count(canvases.canvases.map(\.row)),
            .routes: count(routes.routes.map(\.row)),
            .integrations: (records ?? []).filter { $0.userId == userId && $0.scheme == CollectionScheme.userE2ee.rawValue }.count,
        ]
    }
}
