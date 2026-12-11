import Foundation
import Observation

/// The open conversation and the user's access (`ask.store.ts`).
@Observable
final class AskStore {
    static let shared = AskStore()

    var access: AskAccess?
    private(set) var exchanges: [AskExchange] = []
    private(set) var threadId: String?
    private(set) var threadCreatedAt = Date.now

    var current: AskExchange? { exchanges.last }
    var isRunning: Bool { current?.status == .running }
    var isOffered: Bool { AskText.isOffered(access) }
    /// A question in the search field goes to Ask first (`suggest`, 11b's synced `ask` section).
    var suggests: Bool { isOffered && Self.preference("suggest") }
    /// Ask's reach and cited places are on the map: Ask is open and nothing covers it.
    var isOnMap = false
    /// Ask is in the content stack; a question that ends while it isn't is reported on the dashboard (30).
    private(set) var isOpen = false
    private(set) var unseen: TileStatuses.AskUnseen?

    static func preference(_ key: String) -> Bool {
        AskPreferencesStore.shared.preferences.json[key]?.boolValue ?? true
    }

    /// The places the latest answer cites, else its drafts that already sit somewhere.
    var mapPlaces: [Place] {
        guard let current else { return [] }
        return current.places.isEmpty ? current.drafts.map(\.place).filter { $0.geometry != nil } : current.places.map(\.place)
    }

    func start(_ question: String, skill: String?, placeId: String?, point: AskPoint?, followUp: Bool) {
        if !followUp || threadId == nil {
            threadId = UUID().uuidString.lowercased()
            threadCreatedAt = .now
        }
        exchanges = AskReducer.start(exchanges, question: question, skill: skill, placeId: placeId, point: point, followUp: followUp, now: .now)
    }

    func apply(_ event: AskEvent) { finishing { exchanges = AskReducer.apply(event, to: exchanges, now: .now) } }
    func setPlan(_ id: UUID, _ plan: AskTripPlan) {
        guard let index = exchanges.firstIndex(where: { $0.id == id }) else { return }
        exchanges[index].plan = plan
    }

    func fail(_ message: String) { finishing { exchanges = AskReducer.fail(exchanges, message: message, now: .now) } }

    func enter() {
        isOpen = true
        unseen = nil
    }

    func leave() { isOpen = false }

    private func finishing(_ change: () -> Void) {
        let wasRunning = isRunning
        change()
        guard wasRunning, !isOpen, let status = current?.status, status != .running else { return }
        unseen = status == .error ? .error : .done
    }

    /// Stop: the running exchange goes, and its question comes back for the composer.
    func removeRunning() -> String? {
        guard let current, current.status == .running else { return nil }
        exchanges.removeLast()
        return current.question
    }

    /// Reopens a saved conversation without asking anything; follow-ups go into the same thread.
    func restore(_ thread: AskThread) {
        exchanges = thread.exchanges
        threadId = thread.id
        threadCreatedAt = Date(timeIntervalSince1970: thread.createdAt / 1000)
    }

    func reset() {
        exchanges = []
        threadId = nil
        unseen = nil
    }
}
