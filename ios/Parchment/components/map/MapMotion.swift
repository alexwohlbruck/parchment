import UIKit

/// Reduce Motion for the camera: flights become jumps (24a).
@MainActor
enum MapMotion {
    static var reduced: Bool { reduced(system: UIAccessibility.isReduceMotionEnabled, power: .shared) }

    static func reduced(system: Bool, power: PowerStore) -> Bool { system || power.reducesMotion }

    static func duration(_ seconds: TimeInterval) -> TimeInterval { reduced ? 0 : seconds }
}
