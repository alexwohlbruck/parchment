import Foundation

/// `notes.store.ts`'s cache: the notes seen, capped at the newest 500, and when each tile was last fetched. Both last
/// a day.
nonisolated struct NotesCache: Codable, Equatable, Sendable {
    static let ttl: TimeInterval = 24 * 60 * 60
    static let maxNotes = 500

    var notes: [Int: OsmNote] = [:]
    var loadedTiles: [String: Date] = [:]
    var updatedAt: Date = .distantPast

    func isExpired(at now: Date) -> Bool { now.timeIntervalSince(updatedAt) > Self.ttl }

    /// The tiles in `bbox` to fetch: never fetched, or fetched over a day ago.
    func unloadedTiles(in bbox: NoteTiles.Bbox, at now: Date) -> [String] {
        NoteTiles.tiles(for: bbox).filter { tile in
            loadedTiles[tile].map { now.timeIntervalSince($0) > Self.ttl } ?? true
        }
    }

    mutating func markLoaded(_ tiles: [String], at now: Date) {
        for tile in tiles { loadedTiles[tile] = now }
        loadedTiles = loadedTiles.filter { now.timeIntervalSince($0.value) <= Self.ttl }
        updatedAt = now
    }

    mutating func merge(_ incoming: [OsmNote], at now: Date) {
        for note in incoming { notes[note.id] = note }
        if notes.count > Self.maxNotes {
            let kept = notes.values.sorted { $0.createdAt > $1.createdAt }.prefix(Self.maxNotes)
            notes = Dictionary(uniqueKeysWithValues: kept.map { ($0.id, $0) })
        }
        updatedAt = now
    }

    func notes(in bbox: NoteTiles.Bbox) -> [OsmNote] {
        notes.values.filter { bbox.contains(lat: $0.lat, lng: $0.lng) }.sorted { $0.id < $1.id }
    }
}
