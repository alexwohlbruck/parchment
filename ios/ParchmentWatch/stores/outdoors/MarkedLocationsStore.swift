import Foundation
import Observation
import ParchmentKit
import WatchKit

/// Locations marked on the watch map (31n): up to 50, kept on the watch and handed to the phone, which seals them into
/// the private *Marked locations* collection.
@Observable
final class MarkedLocationsStore {
    static let shared = MarkedLocationsStore()

    private struct Stored: Codable {
        var locations: [MarkedLocation] = []
        var unsent: [String] = []
    }

    private(set) var locations: [MarkedLocation] = []
    @ObservationIgnored private var unsent: [String] = []
    @ObservationIgnored private var flushing = false

    private static let file = "marked-locations.json"

    init() {
        let stored = WatchFiles.read(Stored.self, from: Self.file)
        locations = stored?.locations ?? []
        unsent = stored?.unsent ?? []
    }

    @discardableResult
    func mark(_ coordinates: Coordinates, elevation: Double?, now: Date = .now) -> MarkedLocation {
        let marked = MarkedLocation(id: UUID().uuidString.lowercased(), lat: coordinates.lat, lng: coordinates.lng, elevation: elevation,
                                    createdAt: Int64(now.timeIntervalSince1970 * 1000))
        locations = MarkedLocations.adding(marked, to: locations)
        unsent = (unsent + [marked.id]).filter { id in locations.contains { $0.id == id } }
        save()
        Task { await flush() }
        return marked
    }

    /// Where the watch stands now, with the confirmation haptic. Nil without a fix.
    @discardableResult
    func markHere() -> MarkedLocation? {
        guard let fix = MapLocationService.shared.fix else { return nil }
        WKInterfaceDevice.current().play(.success)
        return mark(fix.coordinates, elevation: AltimeterStore.shared.elevation)
    }

    func location(_ id: String) -> MarkedLocation? {
        locations.first { $0.id == id }
    }

    /// Off this watch; one already in the phone's collection stays there.
    func delete(_ id: String) {
        locations.removeAll { $0.id == id }
        unsent.removeAll { $0 == id }
        save()
    }

    /// Hands the phone what it hasn't had, oldest first, stopping at the first it doesn't take.
    func flush() async {
        guard !flushing, !unsent.isEmpty else { return }
        flushing = true
        defer { flushing = false }
        while let id = unsent.first {
            if let marked = location(id) {
                guard await PhoneLink.shared.send(.addMarkedLocation(marked)) == .ok else { break }
            }
            unsent.removeFirst()
            save()
        }
    }

    func wipe() {
        locations = []
        unsent = []
        WatchFiles.remove(Self.file)
    }

    private func save() {
        WatchFiles.write(Stored(locations: locations, unsent: unsent), to: Self.file)
    }
}
