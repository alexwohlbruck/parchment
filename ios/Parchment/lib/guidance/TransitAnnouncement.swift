import Foundation

nonisolated struct AnnouncedRide: Equatable, Sendable {
    var lineName: String?
    var headsign: String?
    var directionLabel: String?
    var boardingPosition: StationGuidance.BoardingPosition?
}

/// The web's `lib/guidance/transit-announcement.ts`.
nonisolated enum TransitAnnouncement {
    /// What to say for a transit event: the line, the stop it concerns, and where to stand while waiting.
    static func prompt(_ stage: TransitStage, event: TransitEvent, ride: AnnouncedRide?, nowMs: Double) -> TransitPrompt {
        let stop = switch stage {
        case .riding(let r): r.alight
        case .missedStop(_, let alight): alight
        case .toStop(let b), .wait(let b), .missedVehicle(let b): b.stop
        }
        let boarding: BoardingCue? = if case .wait(let b) = stage, let position = ride?.boardingPosition {
            BoardingCue(section: position.section, target: StationGuidance.boardingTarget(position),
                        waitSeconds: StationGuidance.waitWalkSeconds(position, departureMs: b.departureMs, nowMs: nowMs))
        } else {
            nil
        }
        return TransitPrompt(event: event, line: ride?.lineName ?? "", headsign: ride?.headsign, direction: ride?.directionLabel,
                             stop: stop, boarding: boarding)
    }

    /// Events the rider must not miss, felt as well as heard.
    static func isPressing(_ event: TransitEvent) -> Bool {
        event == .alightNow || event == .missedVehicle || event == .missedStop
    }
}
