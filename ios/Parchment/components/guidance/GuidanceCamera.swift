import Foundation
import Observation
import ParchmentKit

/// The guidance camera (`useGuidanceCamera.ts`): following with springs, freed by a gesture and back after 10 s, or the
/// whole-route overview until Resume. Low Power Mode takes the extreme budget, which drops 3D.
@Observable
final class GuidanceCamera {
    private(set) var gesture = CameraGesture()
    var mode: CameraMode

    @ObservationIgnored private var follow = FollowCamera(zoom: 16, pitch: 0, bearing: 0)
    @ObservationIgnored private var synced = false

    init(mode: CameraMode) {
        self.mode = mode
    }

    var state: CameraState { gesture.state }

    var budget: NavPowerBudget { NavPowerBudget.of(ProcessInfo.processInfo.isLowPowerModeEnabled ? .extreme : .off) }

    var effectiveMode: CameraMode { budget.cameraMode(mode) }

    func userMoved(at t: Double) {
        gesture.gestureBegan()
        gesture.gestureEnded(at: t)
    }

    func resume() {
        gesture.follow()
        synced = false
    }

    func toggleOverview() {
        if gesture.state == .overview { resume() } else { gesture.showOverview() }
    }

    func release() { gesture.release() }

    /// The camera button while following: the next mode the budget allows.
    func cycleMode() {
        mode = budget.nextCameraMode(after: effectiveMode)
    }

    /// The next following frame, or nil when the camera isn't following.
    func frame(route: NavRoute, puck: PuckState, bearingMode: BearingMode, visible: VisibleMap, current: (zoom: Double, pitch: Double, bearing: Double)?,
               lift: Double = 0, facing: Facing? = nil, t: Double) -> CameraFrame? {
        // Observation notifies on every write, so the gesture is only written when following resumes.
        var resumed = gesture
        if resumed.resumeIfDue(at: t) {
            gesture = resumed
            synced = false
        }
        guard gesture.state == .following else { return nil }
        if !synced, let current {
            follow.sync(zoom: current.zoom, pitch: current.pitch, bearing: current.bearing)
            synced = true
        }
        return follow.frame(route: route, puck: puck, mode: effectiveMode, bearingMode: bearingMode, visible: visible,
                            facing: facing, budget: budget, lift: lift, t: t)
    }
}
