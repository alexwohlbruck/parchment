import Foundation

nonisolated enum CameraState: String, Equatable, Sendable {
    case following, free, overview
}

/// The web's `lib/guidance/camera-gesture.ts` and the resume timer of `useGuidanceCamera.ts`: what the user's own
/// pans, pinches and rotations do to the navigation camera. Whether a move is the user's is the map view's to say.
nonisolated struct CameraGesture: Equatable, Sendable {
    /// Free browsing goes back to following this long after the last gesture ends.
    static let autoResumeSec = 10.0

    private(set) var state = CameraState.following
    /// When free browsing resumes following, seconds.
    private(set) var resumeAt: Double?

    /// A pan, zoom, rotate or pitch breaks out of following; overview stays put until resumed.
    static func stateAfterGesture(_ state: CameraState) -> CameraState {
        state == .following ? .free : state
    }

    mutating func gestureBegan() {
        resumeAt = nil
        state = Self.stateAfterGesture(state)
    }

    mutating func gestureEnded(at t: Double) {
        guard state == .free else { return }
        resumeAt = t + Self.autoResumeSec
    }

    /// True once, when the resume timer runs out and following picks up again.
    mutating func resumeIfDue(at t: Double) -> Bool {
        guard state == .free, let resumeAt, t >= resumeAt else { return false }
        follow()
        return true
    }

    mutating func follow() {
        state = .following
        resumeAt = nil
    }

    mutating func showOverview() {
        state = .overview
        resumeAt = nil
    }

    /// Arrived: the camera settles on the destination and stays where the user leaves it.
    mutating func release() {
        state = .free
        resumeAt = nil
    }
}
