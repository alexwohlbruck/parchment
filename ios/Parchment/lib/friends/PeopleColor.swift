import Foundation
import ParchmentKit

/// `colorForHandle`: the same person gets the same palette colour on every canvas and device, from a 31-hash of the
/// handle's UTF-16 code units.
nonisolated enum PeopleColor {
    static let palette = ["cobalt", "coral", "forest", "violet", "amber", "teal", "magenta", "iris"]

    static func name(for handle: String) -> String {
        var hash: UInt32 = 0
        for unit in handle.utf16 { hash = hash &* 31 &+ UInt32(unit) }
        return palette[Int(hash % UInt32(palette.count))]
    }
}

/// One friend's position as a canvas People layer draws it (22b).
nonisolated struct CanvasPerson: Equatable, Sendable {
    var handle: String
    var name: String
    var position: Coordinates
}
