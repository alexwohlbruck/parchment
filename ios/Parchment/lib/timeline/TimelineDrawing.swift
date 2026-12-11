import Foundation
import ParchmentKit

/// The open Timeline's day as the map draws it.
nonisolated struct TimelineDrawing: Equatable, Sendable {
    struct Path: Equatable, Sendable {
        var mode: String
        var points: [Coordinates]
    }

    /// A transit leg, with its line's GTFS colour when the feed has one.
    struct Ride: Equatable, Sendable {
        var lineColor: String?
        var points: [Coordinates]
    }

    var paths: [Path]
    var rides: [Ride]
    var stops: [Coordinates]

    init(entries: [LocationHistoryEntry]) {
        var paths: [Path] = []
        var rides: [Ride] = []
        var stops: [Coordinates] = []
        for entry in entries {
            switch entry {
            case .stop(let stop): stops.append(stop.coordinate)
            case .segment(let segment):
                if segment.geometry.count >= 2 { paths.append(Path(mode: segment.mode, points: segment.geometry)) }
                rides += (segment.transitLegs ?? []).filter { $0.geometry.count >= 2 }.map {
                    Ride(lineColor: $0.line.color, points: $0.geometry)
                }
            }
        }
        self.paths = paths
        self.rides = rides
        self.stops = stops
    }

    var isEmpty: Bool { paths.isEmpty && stops.isEmpty }

    /// Every stop and path point, for the camera.
    var points: [Coordinates] { stops + paths.flatMap(\.points) }
}
