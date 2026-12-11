import Foundation
import ParchmentKit

/// One driving route in the car's preview (14h-a): how it reads beside the others.
nonisolated struct CarRouteChoice: Equatable, Sendable {
    var trip: TripOption
    /// "via {street}", from the longest named road.
    var via: String?
    /// "Fastest", or how much slower than the fastest.
    var comparison: String
    /// Duration · distance.
    var summary: String
}

nonisolated enum CarRoutes {
    /// CarPlay's trip preview and Android's list both stop at three.
    static let maxChoices = 3

    /// The road the route spends longest on, by distance, from its driving steps' street names.
    static func viaStreet(_ trip: TripOption) -> String? {
        var meters: [String: Double] = [:]
        var order: [String] = []
        for segment in trip.segments where TravelMode.canonical(segment.mode) == "driving" {
            for step in segment.raw["instructions"]?.arrayValue ?? [] {
                guard let object = step.objectValue, let instruction = NavInstruction(json: object),
                      let name = (instruction.streetName ?? instruction.streetRef)?.trimmingCharacters(in: .whitespaces).nilIfEmpty
                else { continue }
                if meters[name] == nil { order.append(name) }
                meters[name, default: 0] += instruction.distance
            }
        }
        return order.max { meters[$0, default: 0] < meters[$1, default: 0] }
    }

    /// A drive, perhaps with a walk to or from the car; transit and cycling stay on the phone.
    static func isDrive(_ trip: TripOption) -> Bool {
        let modes = trip.segments.map { TravelMode.canonical($0.mode) }
        return modes.contains("driving") && modes.allSatisfy { $0 == "driving" || $0 == "walking" }
    }

    static func line(_ trip: TripOption) -> [Coordinates] { trip.segments.flatMap(\.geometry) }

    /// Up to three driving trips, fastest first, each labelled against the fastest.
    static func choices(_ trips: [TripOption], metric: Bool) -> [CarRouteChoice] {
        let driving = trips.filter(isDrive)
            .sorted { $0.totalDuration < $1.totalDuration }
            .prefix(maxChoices)
        guard let fastest = driving.first?.totalDuration else { return [] }
        return driving.enumerated().map { index, trip in
            let slower = trip.totalDuration - fastest
            let comparison = index == 0 || slower < 60
                ? t("guidance.car.preview.fastest")
                : t("guidance.alternatives.slower", ["duration": DurationFormat.long(slower)])
            return CarRouteChoice(
                trip: trip,
                via: viaStreet(trip).map { t("guidance.alternatives.via", ["street": $0]) },
                comparison: comparison,
                summary: "\(DurationFormat.long(trip.totalDuration)) · \(DistanceFormat.format(meters: trip.totalDistance, units: metric ? .metric : .imperial))"
            )
        }
    }
}
