import Foundation
import ParchmentKit

/// The web's `trip-advice-status.ts`: advice as one line, a word to act on and the facts behind it.
nonisolated enum TripAdviceStatus {
    /// The trip page has the walk-vs-train race and the board; a result row has neither.
    enum Surface: Sendable { case header, card }

    enum Tone: Sendable { case plain, hurry, run, muted, miss, doubt, cancelled }

    struct Status: Equatable, Sendable {
        var kind: TripAdvice.Kind?
        var word: String?
        var tone: Tone
        var details: [String]
    }

    private static func clock(_ ms: Double) -> String { TripDisplay.clockCompact(Date(timeIntervalSince1970: ms / 1000)) }
    private static func s(_ key: String, _ args: [String: Any] = [:]) -> String { t("directions.advice.status.\(key)", args) }

    static func crossoverText(_ crossover: TripAdvice.Crossover) -> String {
        t("directions.advice.crossover", ["mode": t("directions.advice.modes.\(crossover.mode)"), "time": clock(crossover.atMs)])
    }

    private static func spare(_ race: TripAdvice.Race, surface: Surface) -> String {
        if race.spareMs < 0 {
            let short = max(1, Int(TripAdvice.minutes(-race.spareMs).rounded(.up)))
            return surface == .header && race.runFactor != nil ? s("shortWalking", ["minutes": short]) : s("short", ["minutes": short])
        }
        let spare = Int(TripAdvice.minutes(race.spareMs).rounded(.down))
        return spare < 1 ? s("spareNone") : s("spare", ["minutes": spare])
    }

    private static func word(_ state: TripAdvice.State, now: Double) -> String? {
        switch state {
        case .by(let leaveBy, let future):
            if future { return s("leaveAt", ["time": clock(leaveBy)]) }
            let minutes = Int(TripAdvice.minutes(leaveBy - now).rounded(.down))
            return minutes < 1 ? t("directions.advice.short.leave") : s("leaveIn", ["minutes": minutes])
        case .frequent(let every): return s("every", ["minutes": every])
        case .missed(_, let left): return t("directions.advice.short.\(left ? "missed" : "tooFar")")
        case .gone: return s("gone")
        default: return t("directions.advice.short.\(state.kind.rawValue)")
        }
    }

    private static func details(_ state: TripAdvice.State, surface: Surface) -> [String] {
        let header = surface == .header
        let next = { (later: Int?) in later.map { [s("next", ["minutes": $0])] } ?? [] }
        switch state {
        case .leave(let later, let race): return (header ? [spare(race, surface: surface)] : []) + next(later)
        case .hurry(let race, let n), .run(let race, let n):
            return [header ? spare(race, surface: surface) : clock(race.departAtMs)] + next(n?.laterMin)
        case .missed(let departAt, _): return header ? [s("nextAt", ["time": clock(departAt)])] : [s("finding")]
        case .gone: return [s("finding")]
        default: return []
        }
    }

    /// One line of advice; a result row also carries a tight change, which the trip page shows on the change itself.
    static func status(_ advice: TripAdvice.Advice, now: Double, surface: Surface) -> Status? {
        var lines = advice.state.map { details($0, surface: surface) } ?? []
        let said = advice.state.flatMap { word($0, now: now) }
        if surface == .card, let tight = advice.tight, advice.state?.kind != .missed, advice.state?.kind != .gone {
            lines.append(s("change", ["minutes": tight.minutes]))
        }
        guard said != nil || !lines.isEmpty else { return nil }
        return Status(kind: advice.state?.kind, word: said, tone: advice.state.map { tone($0.kind) } ?? .plain, details: lines)
    }

    static func tone(_ kind: TripAdvice.Kind) -> Tone {
        switch kind {
        case .hurry: .hurry
        case .run: .run
        case .missed, .gone: .muted
        default: .plain
        }
    }

    /// The board's word for the planned run, matching the advice.
    static func reach(_ state: TripAdvice.State?) -> TransitReachability.State {
        switch state {
        case .hurry: .hurry
        case .run: .run
        case .missed(_, let left): left ? .departed : .unreachable
        case .gone: .unreachable
        default: .ok
        }
    }

    /// The short word every surface uses for how reachable a run is; none when it's comfortable.
    static func reachWord(_ state: TransitReachability.State) -> (word: String, tone: Tone)? {
        switch state {
        case .departed: (t("directions.advice.short.missed"), .miss)
        case .unreachable: (t("directions.advice.short.tooFar"), .miss)
        case .run: (t("directions.advice.short.run"), .run)
        case .hurry: (t("directions.advice.short.hurry"), .hurry)
        case .ok: nil
        }
    }
}
