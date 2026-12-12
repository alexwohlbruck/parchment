import Foundation

public nonisolated struct AnnouncedRide: Equatable, Sendable {
    public var lineName: String?
    public var headsign: String?
    public var directionLabel: String?
    public var boardingPosition: StationGuidance.BoardingPosition?

    public init(lineName: String? = nil, headsign: String? = nil, directionLabel: String? = nil, boardingPosition: StationGuidance.BoardingPosition? = nil) {
        self.lineName = lineName
        self.headsign = headsign
        self.directionLabel = directionLabel
        self.boardingPosition = boardingPosition
    }
}

/// The web's `lib/guidance/transit-announcement.ts`.
public nonisolated enum TransitAnnouncement {
    /// What to say for a transit event: the line, the stop it concerns, and where to stand while waiting.
    public static func prompt(_ stage: TransitStage, event: TransitEvent, ride: AnnouncedRide?, nowMs: Double) -> TransitPrompt {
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
    public static func isPressing(_ event: TransitEvent) -> Bool {
        event == .alightNow || event == .missedVehicle || event == .missedStop
    }
}
