import Foundation
import ParchmentKit

// The web's `lib/guidance/after-ride.ts`: what a rider does once off a ride, change to another line, walk out to the
// destination, or carry on some other way.

nonisolated struct AfterRideSegment: Equatable, Sendable {
    var guided: StationGuidance.Segment
    var duration: Double?
    var lineColor: String?
    var lineTextColor: String?
    var arrivalStop: String?
    var endLabel: String?

    var mode: String { guided.mode }
}

nonisolated extension AfterRideSegment {
    init(_ segment: TimelineSegment) {
        self.init(guided: StationGuidance.Segment(segment), duration: segment.duration, lineColor: segment.lineColor,
                  lineTextColor: segment.lineTextColor, arrivalStop: segment.transitDetails?["arrivalStop"]?["name"]?.stringValue,
                  endLabel: segment.end?["label"]?.stringValue)
    }
}

nonisolated struct NextLine: Equatable, Sendable {
    var name: String
    var color: String?
    var textColor: String?
    var toward: String?
}

nonisolated enum AfterRide: Equatable, Sendable {
    case transfer(line: NextLine, transfer: StationGuidance.Transfer?, walkSec: Double?)
    case walk(seconds: Double, to: String?, exit: String?)
    case travel(mode: String, seconds: Double, to: String?)
    case arrive(to: String?)

    private static func lineOf(_ ride: AfterRideSegment) -> NextLine {
        NextLine(name: ride.guided.lineName ?? "", color: ride.lineColor, textColor: ride.lineTextColor,
                 toward: ride.guided.directionLabel?.nilIfEmpty ?? ride.guided.headsign?.nilIfEmpty)
    }

    /// What follows getting off the ride at `index`.
    static func of(_ segments: [AfterRideSegment], index: Int) -> AfterRide? {
        func at(_ i: Int) -> AfterRideSegment? { segments.indices.contains(i) ? segments[i] : nil }
        guard let ride = at(index), ride.mode == "transit" else { return nil }
        guard let next = at(index + 1) else { return .arrive(to: ride.endLabel ?? ride.arrivalStop) }
        let guided = segments.map(\.guided)
        if next.mode == "transit" { return .transfer(line: lineOf(next), transfer: StationGuidance.transfer(guided, at: index + 1), walkSec: nil) }
        let seconds = next.duration ?? 0
        if next.mode == "walking", let then = at(index + 2), then.mode == "transit" {
            let transfer = StationGuidance.transfer(guided, at: index + 1)
            return .transfer(line: lineOf(then), transfer: transfer, walkSec: transfer == nil ? seconds : nil)
        }
        if next.mode == "walking" { return .walk(seconds: seconds, to: next.endLabel, exit: ride.guided.exit?.label) }
        return .travel(mode: next.mode, seconds: seconds, to: next.endLabel)
    }
}
