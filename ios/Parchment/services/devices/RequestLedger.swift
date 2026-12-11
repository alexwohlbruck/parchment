import Foundation

/// What the app and the Location Push Service Extension share about requests, in the App Group: the last 20 answered
/// ids, so whichever answers first wins, and the hourly fix budget.
nonisolated struct RequestLedger: Sendable {
    static let group = "group.app.parchment"
    private static let answeredKey = "location-requests:answered"
    private static let budgetKey = "location-requests:budget"
    private static let keep = 20

    private var defaults: UserDefaults { UserDefaults(suiteName: Self.group) ?? .standard }

    /// True the first time an id is claimed; false when it was already answered here or in the other process.
    func claim(_ requestId: String) -> Bool {
        var answered = defaults.stringArray(forKey: Self.answeredKey) ?? []
        guard !answered.contains(requestId) else { return false }
        answered.append(requestId)
        defaults.set(Array(answered.suffix(Self.keep)), forKey: Self.answeredKey)
        return true
    }

    var budget: RequestFix.Budget {
        get {
            defaults.data(forKey: Self.budgetKey).flatMap { try? JSONDecoder().decode(RequestFix.Budget.self, from: $0) } ?? .init()
        }
        nonmutating set { defaults.set(try? JSONEncoder().encode(newValue), forKey: Self.budgetKey) }
    }

    func record(_ accuracy: RequestFix.Accuracy, at now: Date = .now) {
        var next = budget
        next.record(accuracy, at: now)
        budget = next
    }
}
