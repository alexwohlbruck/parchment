import Foundation
import ParchmentKit

/// A turn on the trip, by segment and its index in that segment's instructions.
nonisolated struct InstructionKey: Hashable, Sendable {
    var segment: Int
    var instruction: Int
}

nonisolated struct InstructionPoint: Equatable, Sendable {
    var key: InstructionKey
    var point: Coordinates
    var mode: String
}

/// What the trip page draws over its trip (`trip-group.ts` colour by, `trip-instructions-layer.ts`, `trip-stops-layer.ts`).
nonisolated struct TripPageDrawing: Equatable, Sendable {
    var tripId: String
    /// The profile each coloured segment draws by.
    var profiles: [Int: RouteProfile] = [:]
    var instructionPoints: [InstructionPoint] = []
    var highlighted: InstructionKey?
    var placeStops: [TripPlaceStop] = []

    /// Every instruction with a coordinate, indexed by its place in the segment's own list.
    static func instructionPoints(_ trip: TripOption, details: [LegDetail]) -> [InstructionPoint] {
        zip(trip.segments, details).enumerated().flatMap { segmentIndex, pair in
            pair.1.instructions.enumerated().compactMap { index, instruction in
                instruction.coordinate.map {
                    InstructionPoint(key: InstructionKey(segment: segmentIndex, instruction: index), point: $0, mode: pair.0.mode)
                }
            }
        }
    }
}
