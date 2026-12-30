import Foundation
import Observation
import ParchmentKit

/// The watch's own recents (31j): kept on the watch and passed to the phone for 13d's synced list whenever it's in reach.
@Observable
final class WatchRecentsStore {
    static let shared = WatchRecentsStore()

    private struct Stored: Codable {
        var recents: [WatchRecent] = []
        /// Not yet handed to the phone.
        var unsent: [WatchContext.Recent] = []
    }

    private(set) var recents: [WatchRecent] = []
    @ObservationIgnored private var unsent: [WatchContext.Recent] = []
    @ObservationIgnored private var flushing = false

    private static let file = "watch-recents.json"

    init() {
        let stored = AppGroup.read(Self.file).flatMap { try? JSONDecoder().decode(Stored.self, from: $0) }
        recents = stored?.recents ?? []
        unsent = stored?.unsent ?? []
    }

    func add(_ recent: WatchContext.Recent, now: Date = .now) {
        recents = WatchRecents.adding(recent, to: recents, at: now)
        unsent = Array((unsent + [recent]).suffix(WatchRecents.capacity))
        save()
        Task { await flush() }
    }

    /// Hands what the phone hasn't had yet to it, oldest first, stopping at the first it doesn't take.
    func flush() async {
        guard !flushing, !unsent.isEmpty else { return }
        flushing = true
        defer { flushing = false }
        while let next = unsent.first {
            guard await PhoneLink.shared.send(.addRecent(next)) == .ok else { break }
            unsent.removeFirst()
            save()
        }
    }

    func wipe() {
        recents = []
        unsent = []
        AppGroup.remove(Self.file)
    }

    private func save() {
        try? AppGroup.write(JSONEncoder().encode(Stored(recents: recents, unsent: unsent)), to: Self.file)
    }
}
