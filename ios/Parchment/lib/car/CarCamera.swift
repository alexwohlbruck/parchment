import Foundation

/// A map button on the car's screen, leading first.
nonisolated enum CarMapButton: Equatable, Sendable {
    case view, recenter, pan, zoomIn, zoomOut
}

/// What the car's map buttons do to its camera, as in Maps: zoom steps ride on the following camera instead of leaving
/// it, and only a pan frees the map. Not guiding, the camera follows heading-up unless the driver picked north-up.
nonisolated struct CarCamera: Equatable, Sendable {
    static let zoomSteps = -4.0...4.0

    private(set) var zoomOffset = 0.0
    private(set) var idleNorthUp = false

    mutating func zoom(by levels: Double) {
        zoomOffset = min(Self.zoomSteps.upperBound, max(Self.zoomSteps.lowerBound, zoomOffset + levels))
    }

    mutating func resetZoom() {
        zoomOffset = 0
    }

    mutating func toggleIdleView() {
        idleNorthUp.toggle()
    }

    var idleMode: CameraMode { idleNorthUp ? .northUp : .headingUp }

    /// CarPlay shows four at most: the view button turns into Recenter while the map is free. Its arrows leave room
    /// for two, so they keep zoom.
    static func buttons(following: Bool, panning: Bool = false) -> [CarMapButton] {
        panning ? [.zoomIn, .zoomOut] : [following ? .view : .recenter, .pan, .zoomIn, .zoomOut]
    }
}
