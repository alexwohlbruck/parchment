import Foundation

/// How a mouse and trackpad drive the map (24c). Pinch zooms and a trackpad twist rotates in both schemes, and
/// ⌥-drag rotates and ⇧-drag tilts in both.
nonisolated enum PointerGestures: String, CaseIterable, Sendable {
    /// Maps on Mac: two fingers move the map, the wheel zooms, and a secondary click only opens the menu.
    case natural
    /// The web's MapLibre GL JS: two fingers and the wheel zoom, a drag moves the map, and a secondary or ⌃ drag
    /// turns it sideways and tilts it up and down.
    case classic

    enum Action: Equatable, Sendable { case pan, zoom }

    /// `continuous` is a trackpad's scroll; a mouse wheel's notches are discrete.
    func action(continuous: Bool) -> Action {
        continuous && self == .natural ? .pan : .zoom
    }

    /// What a click-and-drag does; nil leaves it to the click alone, as a secondary click's menu.
    func motion(for drag: PointerDrag) -> PointerDrag.Motion? {
        if drag.secondary { return self == .classic ? .rotateAndTilt : nil }
        if drag.option { return .rotate }
        if drag.shift { return .tilt }
        return self == .classic && drag.control ? .rotateAndTilt : .pan
    }
}

/// A click-and-drag: the button held (a two-finger click counts as secondary) and the modifier keys.
nonisolated struct PointerDrag: Equatable, Sendable {
    var secondary = false
    var option = false
    var shift = false
    var control = false

    enum Motion: Equatable, Sendable { case pan, rotate, tilt, rotateAndTilt }

    /// Degrees per point for ⌥ and ⇧ drags, as the compass's drag.
    static let modifierGain = 0.5
    /// GL JS's `dragRotate` defaults: 0.8° of bearing per point across, and 0.5° of tilt per point up.
    static let rotateSpeed = 0.8
    static let pitchSpeed = 0.5

    /// The camera a drag of `translation` from `start` asks for; dragging right raises the bearing, up tilts more.
    static func orientation(_ motion: Motion, from start: (bearing: Double, pitch: Double),
                            translation: CGPoint) -> (bearing: Double, pitch: Double) {
        switch motion {
        case .pan: start
        case .rotate: (start.bearing + translation.x * modifierGain, start.pitch)
        case .tilt: (start.bearing, start.pitch - translation.y * modifierGain)
        case .rotateAndTilt: (start.bearing + translation.x * rotateSpeed, start.pitch - translation.y * pitchSpeed)
        }
    }
}

/// Zoom levels for a scroll over the map, from the points it moved rather than the number of events, so a ratchet
/// wheel's notch, a free-spinning wheel and a trackpad all zoom by how far they actually turned.
nonisolated enum ScrollZoom {
    /// Levels per point of a wheel's scroll. Catalyst animates one ratchet notch as a burst of pans totalling about
    /// `pointsPerNotch` (measured on macOS 26), so a notch zooms `levelsPerNotch`, close to Maps and GL JS.
    static let wheelRate = levelsPerNotch / pointsPerNotch
    static let pointsPerNotch = 100.0
    static let levelsPerNotch = 0.125
    /// MapLibre GL JS's trackpad rate, one level per 100 points.
    static let trackpadRate = 1.0 / 100
    /// No single event zooms further than this, however fast the wheel spins.
    static let maxStep = 0.5

    /// Scrolling up (content moving down, a positive translation) zooms in.
    static func levels(translation: Double, continuous: Bool) -> Double {
        let levels = translation * (continuous ? trackpadRate : wheelRate)
        return min(max(levels, -maxStep), maxStep)
    }
}
