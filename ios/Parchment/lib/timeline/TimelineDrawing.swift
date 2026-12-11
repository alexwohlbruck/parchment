import Foundation
import ParchmentKit

/// The open Timeline's day as the map draws it.
nonisolated struct TimelineDrawing: Equatable, Sendable {
    struct Path: Equatable, Sendable {
        var mode: String
        var points: [Coordinates]
    }

    var paths: [Path]
    var stops: [Coordinates]

    init(entries: [LocationHistoryEntry]) {
        var paths: [Path] = []
        var stops: [Coordinates] = []
        for entry in entries {
            switch entry {
            case .stop(let stop): stops.append(stop.coordinate)
            case .segment(let segment) where segment.geometry.count >= 2: paths.append(Path(mode: segment.mode, points: segment.geometry))
            case .segment: break
            }
        }
        self.paths = paths
        self.stops = stops
    }

    var isEmpty: Bool { paths.isEmpty && stops.isEmpty }

    /// Every stop and path point, for the camera.
    var points: [Coordinates] { stops + paths.flatMap(\.points) }
}
