import Foundation

/// The web's `lib/guidance/transit-stage-text.ts` and `line-sequence.ts`: the words a transit stage leads with.
public nonisolated enum TransitStageText {
    private static let departingNowSec = 30.0

    /// "Departs in 4m", or "Departing now" in its last half minute.
    public static func departure(_ departureMs: Double, nowMs: Double, translate: Translator = appTranslate) -> String {
        let sec = (departureMs - nowMs) / 1000
        return sec < departingNowSec
            ? translate("guidance.transit.departingNow", [:])
            : translate("guidance.transit.departsIn", ["duration": DurationFormat.compact(sec)])
    }

    /// When to get off, as the ride's headline.
    public static func alight(_ ride: TransitRide, translate: Translator = appTranslate) -> String {
        if ride.alighting { return translate("guidance.transit.getOffNow", [:]) }
        return ride.stopsLeft == 1 ? translate("guidance.transit.getOffNext", [:]) : translate("guidance.transit.getOffAt", ["stop": ride.alight])
    }

    /// The line a waiting or riding stage leads with, or nil for a stage that needs the full card.
    public static func headline(_ stage: TransitStage, nowMs: Double, translate: Translator = appTranslate) -> String? {
        switch stage {
        case .wait(let boarding): departure(boarding.departureMs, nowMs: nowMs, translate: translate)
        case .riding(let ride): alight(ride, translate: translate)
        default: nil
        }
    }

    /// The line under a stage's headline: the line and where it's heading while waiting, the stops left aboard.
    public static func detail(_ stage: TransitStage, segment: TransitSegmentInput?, translate: Translator = appTranslate) -> String? {
        switch stage {
        case .wait(let boarding):
            let toward = segment?.directionLabel?.nilIfEmpty ?? segment?.headsign?.nilIfEmpty
            return [segment?.lineName?.nilIfEmpty, toward].compactMap { $0 }.joined(separator: " → ").nilIfEmpty
                ?? translate("guidance.transit.from", ["stop": boarding.stop])
        case .riding(let ride):
            if ride.alighting { return ride.alight }
            let stops = t("guidance.transit.stopsLeft", ["n": ride.stopsLeft], count: ride.stopsLeft)
            return ride.stopsLeft > 1 ? "\(translate("guidance.transit.nextStop", ["stop": ride.nextStop])) · \(stops)" : ride.alight
        default:
            return nil
        }
    }

    /// "A", "A, then the F", "A, then the F, then the 7".
    public static func lineSequence(_ lines: [String], translate: Translator = appTranslate) -> String {
        let named = lines.filter { !$0.isEmpty }
        guard let first = named.first else { return "" }
        return named.dropFirst().reduce(first) { translate("guidance.itinerary.thenLine", ["lines": $0, "line": $1]) }
    }
}
