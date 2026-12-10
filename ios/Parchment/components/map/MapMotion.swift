import UIKit

/// Reduce Motion for the camera: flights become jumps (24a).
@MainActor
enum MapMotion {
    static var reduced: Bool { UIAccessibility.isReduceMotionEnabled }

    static func duration(_ seconds: TimeInterval) -> TimeInterval { reduced ? 0 : seconds }
}
