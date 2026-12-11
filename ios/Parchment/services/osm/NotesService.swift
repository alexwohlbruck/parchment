import Foundation
import ParchmentKit

/// `notes.service.ts`: notes by tile, one note, and the writes on them, each landing in `NotesStore`.
@MainActor
final class NotesService {
    static let shared = NotesService()

    struct NewNote: Encodable {
        var lat: Double
        var lng: Double
        var text: String
        var webPlaceId: String?
    }

    private let api: ApiClient
    private let store: NotesStore

    init(api: ApiClient = .shared, store: NotesStore = .shared) {
        self.api = api
        self.store = store
    }

    /// The notes in `bbox`, fetching each tile not seen in a day; nil when the box is too big to show any.
    func notes(in bbox: NoteTiles.Bbox) async -> [OsmNote]? {
        guard bbox.area <= NoteTiles.maxArea else { return nil }
        #if DEBUG
        if LaunchOptions.osmFixture { store.merge(OsmFixture.notes) }
        #endif
        let tiles = store.unloadedTiles(in: bbox)
        var loaded: [String] = []
        var fetched: [OsmNote] = []
        await withTaskGroup(of: (String, [OsmNote]?).self) { group in
            for tile in tiles {
                guard let box = NoteTiles.bbox(ofTile: tile) else { continue }
                group.addTask { [api] in (tile, try? await api.get("notes", query: ["bbox": NoteTiles.string(box)]) as [OsmNote]) }
            }
            for await (tile, notes) in group {
                guard let notes else { continue }
                loaded.append(tile)
                fetched += notes
            }
        }
        store.loaded(loaded, notes: fetched)
        return store.notes(in: bbox)
    }

    func fetch(_ id: Int) async throws -> OsmNote {
        #if DEBUG
        if LaunchOptions.osmFixture, let note = store.note(id) ?? OsmFixture.notes.first(where: { $0.id == id }) { return note }
        #endif
        return landed(try await api.get("notes/\(id)"))
    }

    func comment(_ id: Int, text: String) async throws -> OsmNote {
        try await write(id, "comment", text: text, action: "commented", status: nil)
    }

    func close(_ id: Int, text: String?) async throws -> OsmNote {
        try await write(id, "close", text: text, action: "closed", status: .closed)
    }

    func reopen(_ id: Int, text: String?) async throws -> OsmNote {
        try await write(id, "reopen", text: text, action: "reopened", status: .open)
    }

    func create(_ new: NewNote) async throws -> OsmNote {
        #if DEBUG
        if LaunchOptions.osmFixture { return landed(OsmFixture.created(lat: new.lat, lng: new.lng, text: new.text)) }
        #endif
        return landed(try await api.post("notes", body: new))
    }

    private func write(_ id: Int, _ verb: String, text: String?, action: String, status: OsmNote.Status?) async throws -> OsmNote {
        #if DEBUG
        if LaunchOptions.osmFixture, let current = store.note(id) {
            return landed(OsmFixture.applying(action, text: text, status: status, to: current))
        }
        #endif
        let body = text.map { ["text": $0] } ?? [:]
        return landed(try await api.post("notes/\(id)/\(verb)", body: body))
    }

    private func landed(_ note: OsmNote) -> OsmNote {
        store.merge([note])
        return note
    }
}
