import Foundation

/// How fast the camera is moving the picture, from its springs.
nonisolated struct CameraMotion: Equatable, Sendable {
    /// m/s along the route.
    var speed: Double
    var zoom: Double
    var lat: Double
    var pitch: Double
    /// Spring velocities: zoom levels, degrees and degrees per second.
    var zoomVelocity = 0.0
    var bearingVelocity = 0.0
    var pitchVelocity = 0.0
}

/// The web's `lib/guidance/frame-pacing.ts`: draw only as often as the picture visibly moves.
nonisolated enum FramePacing {
    /// The fastest the camera draws while it turns or zooms, roughly a 60 Hz display.
    static let minFrameSec = 0.016
    /// Sliding straight on, it never needs more than 30 fps.
    static let minPanFrameSec = 0.033
    /// With the next turn this many seconds off or more, the map is only scrolling straight on.
    static let cruiseSec = 20.0
    /// Cruising, the view steps twice as far between frames, at no more than 10 fps.
    private static let cruiseStepGain = 2.0
    static let minCruiseFrameSec = 0.1
    /// Edge swing above this, pt/s, is a camera still settling, which wants every frame it can get.
    private static let cruiseSwingPtPerSec = 4.0
    /// Following, labels ride the map between placements, so they are placed no more often than this.
    static let followPlacementSec = 0.6
    /// Moving, however slowly, the map still steps at least this often.
    static let maxMovingFrameSec = 0.5
    /// At a standstill: enough to keep the puck and labels current.
    static let stillFrameSec = 1.0
    /// Screen motion under this, pt/s, is a standstill.
    private static let stillPtPerSec = 0.5
    /// How far a point near the screen's edge sits from its centre, points.
    private static let edgeRadiusPt = 400.0
    /// Ground nearer the bottom of a pitched view slides faster than at its centre.
    private static let pitchGain = 1.5

    /// How fast the view slides across the screen, and how fast its edges swing as it turns, tilts and zooms; pt/s.
    static func screenSpeed(_ motion: CameraMotion) -> (pan: Double, swing: Double) {
        let gain = 1 + (pitchGain - 1) * min(1, motion.pitch / 60)
        let rad = Double.pi / 180
        let pan = motion.speed / CameraFraming.metersPerPixel(zoom: motion.zoom, lat: motion.lat) * gain
        let swing = (abs(motion.bearingVelocity) * rad + abs(motion.pitchVelocity) * rad + abs(motion.zoomVelocity) * M_LN2) * edgeRadiusPt
        return (pan, swing)
    }

    /// The frame interval that moves the view by about `stepPx` a frame; coarser while `cruising` between turns.
    static func frameIntervalSec(_ motion: CameraMotion, stepPx: Double, cruising: Bool = false) -> Double {
        let (pan, swing) = screenSpeed(motion)
        let perSec = pan + swing
        if perSec < stillPtPerSec { return stillFrameSec }
        if swing > pan { return min(maxMovingFrameSec, max(minFrameSec, stepPx / perSec)) }
        let calm = cruising && swing < cruiseSwingPtPerSec
        let floor = calm ? minCruiseFrameSec : minPanFrameSec
        let step = calm ? stepPx * cruiseStepGain : stepPx
        return min(maxMovingFrameSec, max(floor, step / perSec))
    }
}
