import Foundation
import ParchmentKit

// The web's `lib/guidance/camera-framing.ts`: where the navigation camera wants to be, how much road ahead it shows,
// how tilted and which way up. `FollowCamera` adds the springs and holds `useGuidanceCamera.ts` puts on top.

nonisolated enum CameraMode: String, CaseIterable, Equatable, Sendable {
    case northUp = "north-up"
    case headingUp = "heading-up"
    case follow3d = "follow-3d"

    /// The order the camera button steps through.
    static let cycle: [CameraMode] = [.follow3d, .headingUp, .northUp]

    /// The camera button's symbol for this view.
    var systemImage: String {
        switch self {
        case .follow3d: "cube"
        case .headingUp: "location.north.circle"
        case .northUp: "location.north.line"
        }
    }
}

nonisolated enum BearingMode: String, CaseIterable, Equatable, Sendable {
    case straight
    case lookAhead = "look-ahead"
}

nonisolated struct CameraTuning: Equatable, Sendable {
    /// Seconds of travel the cruising view shows ahead of the puck.
    var aheadSec = 25.0
    /// A maneuver closer than this many seconds takes over the framing.
    var maneuverSec = 12.0
    var pastManeuverMeters = 100.0
    var cruisePitch = 55.0
    var maneuverPitch = 35.0
    /// Puck position as a fraction of the visible map height, from the top.
    var focal = 0.86
    /// Look-ahead bearing: seconds of travel to aim at, and the clamp.
    var lookAheadSec = 4.0
    var lookAheadMaxDeg = 45.0

    static let standard = CameraTuning()
}

/// The compass's pull on the view while the traveller dawdles.
nonisolated struct FacingPull: Equatable, Sendable {
    var bearing: Double
    var weight: Double
}

nonisolated struct FramingInput {
    var route: NavRoute
    var puck: PuckState
    var mode: CameraMode
    var bearingMode: BearingMode
    var travelMode: String
    /// Height of the unobstructed map, points.
    var visibleHeight: Double
    /// Speed to size the view for, m/s; the puck's, floored by `CameraFraming.framingSpeed`, when nil.
    var speed: Double?
    var tuning = CameraTuning.standard
    var facing: FacingPull?
}

nonisolated struct CameraTarget: Equatable, Sendable {
    var zoom: Double
    var pitch: Double
    var bearing: Double
    /// 0 (top) … 1 (bottom) of the visible map where the puck sits.
    var focal: Double
    /// Seconds until the next framed maneuver; infinity when none is near.
    var secondsToManeuver: Double
    /// A maneuver is close enough to be sizing the view instead of speed.
    var framingManeuver: Bool
}

nonisolated enum CameraFraming {
    /// Room kept under the puck for the road-name pill, points.
    static let puckFootroom = 84.0
    /// Zoom is sized to this share of the map, so a lower puck shows more road ahead rather than zooming in.
    private static let framedShare = 0.72
    private static let tileSize = 512.0
    /// WGS84 equatorial circumference, the width of the web-mercator world.
    static let equatorCircumferenceMeters = 40_075_016.686

    /// Where the puck sits, 0 (top) … 1 (bottom) of the visible map; low, but never so low the road name is cut off.
    static func puckFocal(_ mode: CameraMode, tuning: CameraTuning = .standard, visibleHeight: Double) -> Double {
        if mode == .northUp { return 0.5 }
        return max(0.5, min(tuning.focal, 1 - puckFootroom / max(1, visibleHeight)))
    }

    /// The top inset that puts the map's centre, and so the puck, on the focal line; the bottom inset is whatever
    /// covers the map below `visibleTop + visibleHeight`.
    static func topInset(focal: Double, visibleTop: Double, visibleHeight: Double) -> Double {
        visibleTop + (2 * focal - 1) * visibleHeight
    }

    static func metersPerPixel(zoom: Double, lat: Double) -> Double {
        equatorCircumferenceMeters * cos(lat * .pi / 180) / (tileSize * pow(2, zoom))
    }

    /// Zoom at which `meters` of ground spans `pixels` of screen, foreshortened by pitch.
    static func zoomForGroundSpan(meters: Double, pixels: Double, lat: Double, pitch: Double) -> Double {
        let stretch = 1 / max(0.35, cos(pitch * .pi / 180))
        let mpp = meters / max(1, pixels) / stretch
        return log2(equatorCircumferenceMeters * cos(lat * .pi / 180) / (tileSize * mpp))
    }

    /// Continue, keep, merge and ramps don't change which road you're on; framing ignores them.
    private static func isFramed(_ step: NavStep) -> Bool {
        let type = step.instruction.type
        let framedType = ["turn", "roundabout", "destination", "arrive"].contains { type.contains($0) }
        return step.instruction.modifier != "straight" && framedType && !type.contains("keep") && !type.contains("merge")
    }

    private static func framedManeuversAhead(_ route: NavRoute, _ puck: PuckState, within: Double) -> [NavStep] {
        var ahead: [NavStep] = []
        for step in route.steps.dropFirst(puck.stepIndex + 1) {
            if step.startDistance - puck.s > within { break }
            if step.startDistance > puck.s + 1 && isFramed(step) { ahead.append(step) }
        }
        return ahead
    }

    /// Speed the view is sized for: not below a share of the limit, so a red light doesn't zoom in.
    static func framingSpeed(_ route: NavRoute, _ puck: PuckState, travelMode: String) -> Double {
        if travelMode != "driving" { return max(puck.speed, travelMode == "cycling" ? 4 : 1.3) }
        let edge = route.edge(at: puck.s)
        let limitKmh = edge?.speedLimit ?? edge?.averageSpeed ?? 0
        let floor = limitKmh != 0 ? limitKmh / 3.6 * 0.7 : 6
        return max(puck.speed, floor)
    }

    private static func lookAheadBearing(_ route: NavRoute, _ puck: PuckState, _ tuning: CameraTuning) -> Double {
        let distance = max(50, puck.speed * tuning.lookAheadSec)
        let target = route.point(at: min(route.length, puck.s + distance))
        if target == puck.position { return puck.bearing }
        let delta = Bearing.delta(puck.bearing, Geodesy.bearingDeg(puck.position, target))
        return Bearing.normalize(puck.bearing + max(-tuning.lookAheadMaxDeg, min(tuning.lookAheadMaxDeg, delta)))
    }

    static func frame(_ input: FramingInput) -> CameraTarget {
        let tuning = input.tuning, route = input.route, puck = input.puck, mode = input.mode
        let range = ModeProfile.of(input.travelMode).camera
        let speed = input.speed ?? framingSpeed(route, puck, travelMode: input.travelMode)

        let cruise = min(range.maxAhead, max(range.minAhead, speed * tuning.aheadSec))
        let upcoming = framedManeuversAhead(route, puck, within: cruise)
        // Dense junctions (downtown) pull the view in; open road lets it out.
        var ahead = max(range.minAhead, cruise / (1 + 0.15 * Double(upcoming.count)))
        var pitch = mode == .follow3d ? tuning.cruisePitch * range.pitchScale : 0

        let maneuver = upcoming.first
        let toManeuver = maneuver.map { $0.startDistance - puck.s } ?? .infinity
        let zone = max(range.minManeuverZone, speed * tuning.maneuverSec)
        let framingManeuver = maneuver != nil && toManeuver < zone
        if framingManeuver {
            let closeness = 1 - toManeuver / zone
            let framed = max(range.minAhead, toManeuver + tuning.pastManeuverMeters)
            ahead = min(ahead, max(framed, ahead * (1 - closeness)))
            if mode == .follow3d {
                let turnPitch = tuning.maneuverPitch * range.pitchScale
                pitch += (turnPitch - pitch) * closeness
            }
        }

        let focal = puckFocal(mode, tuning: tuning, visibleHeight: input.visibleHeight)
        let aheadPixels = input.visibleHeight * min(focal, framedShare)
        let zoom = min(range.maxZoom, max(range.minZoom, zoomForGroundSpan(meters: ahead, pixels: aheadPixels, lat: puck.position.lat, pitch: pitch)))

        let course = input.bearingMode == .lookAhead ? lookAheadBearing(route, puck, tuning) : puck.bearing
        var bearing = course
        if mode == .northUp {
            bearing = 0
        } else if let facing = input.facing {
            bearing = FacingFilter.blend(course, facing.bearing, weight: facing.weight)
        }

        return CameraTarget(
            zoom: zoom, pitch: pitch, bearing: bearing, focal: focal,
            secondsToManeuver: maneuver != nil ? toManeuver / max(0.5, puck.speed) : .infinity,
            framingManeuver: framingManeuver
        )
    }
}

/// One frame of the following camera.
nonisolated struct CameraFrame: Equatable, Sendable {
    /// The puck: with `topInset` applied it lands on the focal line.
    var center: Coordinates
    var zoom: Double
    var pitch: Double
    var bearing: Double
    var topInset: Double
    /// When to draw the next frame; at least the power budget's floor.
    var nextFrameSec: Double
    /// Metres the centre rides above the ground, with the puck on a bridge deck.
    var lift: Double = 0
}

/// The visible map, in the map view's points.
nonisolated struct VisibleMap: Equatable, Sendable {
    var top: Double
    var height: Double
}

/// The following camera from frame to frame: springs over `CameraFraming.frame`, the speed held in bands, the zoom
/// held through small retargets and the compass held through wobble.
nonisolated struct FollowCamera: Sendable {
    private static let zoomSmoothSec = 1.2
    private static let pitchSmoothSec = 1.0
    private static let bearingSmoothSec = 0.5
    private static let liftSmoothSec = 0.5
    /// Below this the centre stays clamped to the ground.
    private static let liftMinMeters = 0.5
    /// Springs step at most this far, so a long gap between frames doesn't jump the camera.
    private static let maxStepSec = 0.5

    private var zoom: DampedSpring
    private var pitch: DampedSpring
    private var bearing: DampedSpring
    private var lift = DampedSpring(0)
    private var speedBands = FramingSpeed()
    private var heldZoom: Double?
    private var heldFacing: Double?
    private var lastT: Double?

    init(zoom: Double, pitch: Double, bearing: Double) {
        self.zoom = DampedSpring(zoom)
        self.pitch = DampedSpring(pitch)
        self.bearing = DampedSpring(bearing)
    }

    /// Picks up from wherever the map is, as when following resumes after a gesture.
    mutating func sync(zoom: Double, pitch: Double, bearing: Double) {
        self.zoom = DampedSpring(zoom)
        self.pitch = DampedSpring(pitch)
        self.bearing = DampedSpring(bearing)
        heldZoom = nil
        lastT = nil
    }

    /// `t` in seconds; `facing` from `FacingFilter`, for walkers and dawdling cyclists.
    mutating func frame(
        route: NavRoute,
        puck: PuckState,
        mode: CameraMode,
        bearingMode: BearingMode,
        visible: VisibleMap,
        facing: Facing?,
        budget: NavPowerBudget,
        tuning: CameraTuning = .standard,
        lift deckLift: Double = 0,
        t: Double
    ) -> CameraFrame {
        let dt = min(Self.maxStepSec, max(0, t - (lastT ?? t)))
        lastT = t
        let travelMode = route.segment(at: puck.s)?.mode ?? "driving"
        heldFacing = facing?.compass.map { FacingFilter.hold(heldFacing, $0) }
        let pull = heldFacing.flatMap { held in facing.flatMap { $0.weight > 0 ? FacingPull(bearing: held, weight: $0.weight) : nil } }
        let target = CameraFraming.frame(FramingInput(
            route: route, puck: puck, mode: mode, bearingMode: bearingMode, travelMode: travelMode, visibleHeight: visible.height,
            speed: speedBands.step(CameraFraming.framingSpeed(route, puck, travelMode: travelMode), nowSec: t),
            tuning: tuning, facing: pull
        ))
        let held = FramingSpeed.holdZoom(heldZoom, target: target.zoom, framingManeuver: target.framingManeuver)
        heldZoom = held
        zoom.step(to: held, smoothTime: Self.zoomSmoothSec, dt: dt)
        pitch.step(to: target.pitch, smoothTime: Self.pitchSmoothSec, dt: dt)
        bearing.stepAngle(to: target.bearing, smoothTime: Self.bearingSmoothSec, dt: dt)
        lift.step(to: deckLift, smoothTime: Self.liftSmoothSec, dt: dt)

        let motion = CameraMotion(
            speed: puck.speed, zoom: zoom.value, lat: puck.position.lat, pitch: pitch.value,
            zoomVelocity: zoom.velocity, bearingVelocity: bearing.velocity, pitchVelocity: pitch.velocity
        )
        let interval = FramePacing.frameIntervalSec(motion, stepPx: budget.frameStepPx, cruising: target.secondsToManeuver > FramePacing.cruiseSec)
        return CameraFrame(
            center: puck.position, zoom: zoom.value, pitch: pitch.value, bearing: bearing.value,
            topInset: CameraFraming.topInset(focal: target.focal, visibleTop: visible.top, visibleHeight: visible.height),
            nextFrameSec: max(budget.minFrameSec, interval),
            lift: lift.value > Self.liftMinMeters ? lift.value : 0
        )
    }
}
