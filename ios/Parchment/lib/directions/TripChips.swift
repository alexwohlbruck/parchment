import Foundation
import ParchmentKit

// The web's lib/directions/trip-chips.ts: the leg strip under a trip in the list, "walk 5 › B45 › walk 2".

nonisolated struct ChipSegment: Equatable, Sendable {
    var mode: String
    var duration: Double?
    var waitSeconds: Double?
    var routeType: String?
    var lineName: String?
    var lineColor: String?
    var lineTextColor: String?
    var lineShape: String?

    init(mode: String, duration: Double? = nil, waitSeconds: Double? = nil, routeType: String? = nil,
         lineName: String? = nil, lineColor: String? = nil, lineTextColor: String? = nil, lineShape: String? = nil) {
        self.mode = mode
        self.duration = duration
        self.waitSeconds = waitSeconds
        self.routeType = routeType
        self.lineName = lineName
        self.lineColor = lineColor
        self.lineTextColor = lineTextColor
        self.lineShape = lineShape
    }
}

nonisolated enum TripChip: Equatable, Sendable {
    case walk(minutes: Int)
    case transit(label: String?, routeType: String?, color: String?, textColor: String?, shape: String? = nil)
    case vehicle(mode: String, minutes: Int)
}

nonisolated enum TripChips {
    static func chips(_ segments: [ChipSegment]) -> [TripChip] {
        var chips: [TripChip] = []
        for seg in segments {
            let minutes = Int((TripDisplay.movingDuration(duration: seg.duration, waitSeconds: seg.waitSeconds) / 60).rounded())
            switch seg.mode {
            case "walking":
                // A walk that rounds to nothing is a doorway, not a leg.
                guard minutes >= 1 else { continue }
                if case .walk(let before) = chips.last {
                    chips[chips.count - 1] = .walk(minutes: before + minutes)
                } else {
                    chips.append(.walk(minutes: minutes))
                }
            case "transit":
                chips.append(.transit(label: seg.lineName?.nilIfEmpty, routeType: seg.routeType,
                                      color: seg.lineColor?.nilIfEmpty, textColor: seg.lineTextColor?.nilIfEmpty, shape: seg.lineShape))
            default:
                chips.append(.vehicle(mode: seg.mode, minutes: minutes))
            }
        }
        return chips
    }
}
