import Foundation
import Observation

/// `notes.store.ts`: the notes seen so far and when each tile was fetched, kept a day on disk as the web's
/// `notes-cache` is.
@MainActor
@Observable
final class NotesStore {
    static let shared = NotesStore()

    private(set) var cache: NotesCache
    @ObservationIgnored private let file: URL

    init(file: URL = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appending(path: "notes-cache.json")) {
        self.file = file
        let stored = (try? Data(contentsOf: file)).flatMap { try? JSONDecoder().decode(NotesCache.self, from: $0) }
        cache = stored.flatMap { $0.isExpired(at: .now) ? nil : $0 } ?? NotesCache()
    }

    func note(_ id: Int) -> OsmNote? { cache.notes[id] }

    func unloadedTiles(in bbox: NoteTiles.Bbox) -> [String] { cache.unloadedTiles(in: bbox, at: .now) }

    /// Leaves out notes a blocked mapper opened or the user reported.
    func notes(in bbox: NoteTiles.Bbox) -> [OsmNote] {
        cache.notes(in: bbox).filter { !BlocksStore.shared.isHidden(.note($0)) }
    }

    func loaded(_ tiles: [String], notes: [OsmNote]) {
        cache.markLoaded(tiles, at: .now)
        merge(notes)
    }

    func merge(_ notes: [OsmNote]) {
        cache.merge(notes, at: .now)
        guard let data = try? JSONEncoder().encode(cache) else { return }
        try? data.write(to: file, options: .atomic)
    }

    func clear() {
        cache = NotesCache()
        try? FileManager.default.removeItem(at: file)
    }
}
