import Foundation

/// The lock-screen card's progress and transit stage, quantized so they change only as often as the distance does.
public nonisolated enum GuidanceActivityProgress {
    /// Distance travelled over the route's length, to 1 %.
    public static func route(travelled s: Double, length: Double) -> Double? {
        guard length > 0 else { return nil }
        return quantize(s / length, step: 0.01)
    }

    /// How close the next maneuver is over the length of the step leading to it, to 5 %.
    public static func step(distanceToNext: Double?, next: NavStep?, steps: [NavStep]) -> Double? {
        guard let distanceToNext, let next else { return nil }
        let start = next.index > 0 && steps.indices.contains(next.index - 1) ? steps[next.index - 1].startDistance : 0
        let length = next.startDistance - start
        guard length > 0 else { return nil }
        return quantize(1 - distanceToNext / length, step: 0.05)
    }

    /// The card's transit state for a stage, or nil for a stage the full card handles (a missed stop) or a segment with
    /// no line. `transfer` is a walk to a stop after an earlier ride.
    public static func transit(_ stage: TransitStage, segment: TransitSegmentInput?, afterRide: Bool) -> GuidanceActivityAttributes.TransitState? {
        guard let segment, let name = segment.lineName?.nilIfEmpty else { return nil }
        let line = ActivityLine(name: name, color: segment.lineColor, textColor: segment.lineTextColor, mode: segment.routeType)
        let total = segment.intermediateStops.count + 1
        let board = segment.departureStop?.name
        let alight = segment.arrivalStop?.name
        let departure = { (ms: Double) in Date(timeIntervalSince1970: ms / 1000) }
        switch stage {
        case .toStop(let boarding):
            return .init(stage: afterRide ? .transfer : .walkToStop, line: line, departure: departure(boarding.departureMs), stopsTotal: total,
                         alightStop: alight, boardStop: boarding.stop)
        case .wait(let boarding), .missedVehicle(let boarding):
            return .init(stage: .waiting, line: line, departure: departure(boarding.departureMs), stopsTotal: total, alightStop: alight,
                         boardStop: boarding.stop)
        case .riding(let ride):
            return .init(stage: ride.alighting ? .getOff : .riding, line: line, stopsLeft: ride.stopsLeft, stopsTotal: max(total, ride.stopsLeft),
                         alightStop: ride.alight, boardStop: board)
        case .missedStop:
            return nil
        }
    }

    private static func quantize(_ value: Double, step: Double) -> Double {
        min(1, max(0, (value / step).rounded() * step))
    }
}
