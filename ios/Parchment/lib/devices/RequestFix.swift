import Foundation
import ParchmentKit

/// *The device's answer* steps 2–4: which fix answers a request, under the hourly budget and Low Power Mode. Shared by
/// the app and the Location Push Service Extension.
nonisolated enum RequestFix {
    static let freshFor: TimeInterval = 60
    static let stillCacheFor: TimeInterval = 5 * 60
    static let savingStillCacheFor: TimeInterval = 15 * 60
    static let stillAccuracy = 100.0
    static let maxResendAge: TimeInterval = 30 * 60
    static let movingSpeed = 1.0
    static let perHour = 12
    static let highPerHour = 4
    static let savingPerHour = 6

    enum Accuracy: Equatable, Sendable { case high, balanced }

    enum Decision: Equatable, Sendable {
        case cached
        case locate(Accuracy, timeout: TimeInterval)
        case nothing
    }

    struct Cached: Equatable, Sendable {
        var at: Date
        var accuracy: Double?
        var speed: Double?
    }

    struct Context: Equatable, Sendable {
        var now: Date
        var cached: Cached?
        /// Stationary for 3 min, or no 10 m move in 3 min.
        var still: Bool
        /// Motion activity says walking, running, cycling or automotive.
        var activityMoving: Bool
        /// Low Power Mode, Battery Saver, or 11's Battery saver.
        var saving: Bool
        var budget: Budget
    }

    static func decide(_ context: Context) -> Decision {
        let age = context.cached.map { context.now.timeIntervalSince($0.at) }
        if let age, age < freshFor { return .cached }
        let stillWindow = context.saving ? savingStillCacheFor : stillCacheFor
        if context.still, let age, age < stillWindow, let accuracy = context.cached?.accuracy, accuracy <= stillAccuracy {
            return .cached
        }
        let limit = context.saving ? savingPerHour : perHour
        guard context.budget.count(since: context.now) < limit else {
            if let age, age < maxResendAge { return .cached }
            return .nothing
        }
        let moving = context.activityMoving || (context.cached?.speed ?? 0) > movingSpeed
        let high = moving && !context.saving && context.budget.highCount(since: context.now) < highPerHour
        return high ? .locate(.high, timeout: 10) : .locate(.balanced, timeout: 8)
    }

    /// After a timeout: the best fix received, else the cache when it's under 30 min old.
    static func fallback(best: Date?, cached: Date?, now: Date) -> Date? {
        if let best { return best }
        if let cached, now.timeIntervalSince(cached) < maxResendAge { return cached }
        return nil
    }

    /// The new fixes requests took in the last hour.
    struct Budget: Codable, Equatable, Sendable {
        var fixes: [Date] = []
        var high: [Date] = []

        func count(since now: Date) -> Int { fixes.filter { now.timeIntervalSince($0) < 3600 }.count }
        func highCount(since now: Date) -> Int { high.filter { now.timeIntervalSince($0) < 3600 }.count }

        mutating func record(_ accuracy: Accuracy, at now: Date) {
            fixes = fixes.filter { now.timeIntervalSince($0) < 3600 } + [now]
            high = high.filter { now.timeIntervalSince($0) < 3600 } + (accuracy == .high ? [now] : [])
        }
    }
}
