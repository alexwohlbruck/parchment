import Foundation
import ParchmentKit

/// How fast Locate takes the camera to the user, the web's `LocateFlySpeed`.
nonisolated enum LocateFlySpeed: String, CaseIterable, Sendable {
    case instant, fast, normal, slow
}

/// The web's `locateMove`: a jump, or a flight with a fixed time or the engine's own pace.
nonisolated struct LocateMove: Equatable, Sendable {
    static let zoom = 16.0

    enum Kind: Equatable, Sendable {
        case jump
        /// Nil lets the engine pace the flight by distance.
        case fly(duration: TimeInterval?)
    }

    let center: Coordinates
    let zoom: Double
    let kind: Kind

    /// Reduce Motion jumps whatever the speed.
    init(speed: LocateFlySpeed, to center: Coordinates, reducesMotion: Bool = false) {
        self.center = center
        zoom = Self.zoom
        guard !reducesMotion else {
            kind = .jump
            return
        }
        kind = switch speed {
        case .instant: .jump
        case .fast: .fly(duration: 0.5)
        case .normal: .fly(duration: 1.5)
        case .slow: .fly(duration: nil)
        }
    }
}
