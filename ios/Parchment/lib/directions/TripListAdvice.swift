import Foundation
import ParchmentKit

/// The web's `useTripListAdvice`: each result's advice line, the crossover tip, and when a leave-now list re-plans.
nonisolated enum TripListAdvice {
    static let tick: TimeInterval = 10
    static let urgentRescan: TimeInterval = 20
    static let calmRescan: TimeInterval = 60
    static let missedReplanGap: TimeInterval = 10
    private static let urgentKinds: Set<TripAdvice.Kind> = [.hurry, .run, .leave, .missed, .gone]

    static func raw(_ trips: [TripOption], prefs: TripTransitModel.Prefs, now: Date) -> [String: TripAdvice.Advice] {
        let nowMs = now.timeIntervalSince1970 * 1000
        return trips.reduce(into: [:]) { out, trip in
            out[trip.id] = TripAdvice.advice(TripAdvice.Profile(trip.departureProfile), now: nowMs, options: TripAdvice.Options(
                transitBufferMinutes: prefs.bufferMinutes, future: TripAdvice.isFuturePlan(prefs.departureTime, now: nowMs),
                boardsAtMs: TripAdvice.boardsAt(trip.segments),
                runFactor: TripAdvice.walksToFirstStop(trip.segments) ? prefs.runPace : nil))
        }
    }

    static func statuses(_ raw: [String: TripAdvice.Advice], now: Date) -> [String: TripAdviceStatus.Status] {
        raw.compactMapValues { TripAdviceStatus.status($0, now: now.timeIntervalSince1970 * 1000, surface: .card) }
    }

    /// Trips to drop at once: missed or gone, unless that would leave none.
    static func missed(_ raw: [String: TripAdvice.Advice], count: Int) -> Set<String> {
        let ids = Set(raw.filter { [.missed, .gone].contains($0.value.state?.kind) }.keys)
        return ids.count == count ? [] : ids
    }

    /// How long a quiet re-plan waits: short while any row asks to act or the profiles have run out.
    static func rescanInterval(_ raw: [String: TripAdvice.Advice], trips: [TripOption], now: Date) -> TimeInterval {
        let until = TripAdvice.validUntil(trips)
        let expired = until.map { now.timeIntervalSince1970 * 1000 >= $0 } ?? false
        let urgent = expired || raw.values.contains { $0.state.map { urgentKinds.contains($0.kind) } ?? false }
        return urgent ? urgentRescan : calmRescan
    }
}
