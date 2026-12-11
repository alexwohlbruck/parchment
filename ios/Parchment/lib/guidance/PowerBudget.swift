import Foundation

/// Battery saver level: `normal` trims the map's extras, `extreme` keeps only what's needed to get there.
nonisolated enum PowerSaver: String, CaseIterable, Equatable, Sendable {
    case off, normal, extreme
}

/// The web's `lib/guidance/power-budget.ts`: how hard navigation may work the display.
nonisolated struct NavPowerBudget: Equatable, Sendable {
    /// Shortest interval between drawn frames; 0 leaves it to the display.
    var minFrameSec: Double
    /// How far, points, the following camera lets the view slide between frames.
    var frameStepPx: Double
    /// Tilted camera and 3D vehicle models.
    var allow3d: Bool

    static func of(_ saver: PowerSaver) -> NavPowerBudget {
        switch saver {
        case .off: NavPowerBudget(minFrameSec: 0, frameStepPx: 1.5, allow3d: true)
        case .normal: NavPowerBudget(minFrameSec: 0.033, frameStepPx: 3, allow3d: true)
        case .extreme: NavPowerBudget(minFrameSec: 0.066, frameStepPx: 6, allow3d: false)
        }
    }

    /// The camera mode in force: the preference, flattened when 3D isn't allowed.
    func cameraMode(_ mode: CameraMode) -> CameraMode {
        mode == .follow3d && !allow3d ? .headingUp : mode
    }

    /// The camera button's next mode, skipping any this budget flattens.
    func nextCameraMode(after mode: CameraMode) -> CameraMode {
        let modes = CameraMode.cycle.filter { cameraMode($0) == $0 }
        return modes[((modes.firstIndex(of: mode) ?? -1) + 1) % modes.count]
    }
}
