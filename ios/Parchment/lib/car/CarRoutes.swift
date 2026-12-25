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

    static func line(_ trip: TripOption) -> [Coordinates] { trip.segments.flatMap(\.geometry) }

    /// Up to three driving trips, fastest first, each labelled against the fastest.
    static func choices(_ trips: [TripOption], metric: Bool) -> [CarRouteChoice] {
        let driving = trips.filter { CarTrips.isCarTrip($0.segments) }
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
                via: RouteVia.street(trip).map { t("guidance.alternatives.via", ["street": $0]) },
                comparison: comparison,
                summary: "\(DurationFormat.long(trip.totalDuration)) · \(DistanceFormat.format(meters: trip.totalDistance, units: metric ? .metric : .imperial))"
            )
        }
    }
}
