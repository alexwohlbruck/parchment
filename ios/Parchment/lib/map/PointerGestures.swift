import Foundation

/// What a trackpad's two-finger scroll does to the map. A mouse wheel zooms in either mode, and pinch always zooms.
nonisolated enum PointerGestures: String, CaseIterable, Sendable {
    /// The Mac's own: two fingers move the map.
    case natural
    /// The web's: two fingers zoom about the pointer, and the map moves by dragging.
    case classic

    enum Action: Equatable, Sendable { case pan, zoom }

    /// `continuous` is a trackpad's scroll; a mouse wheel's notches are discrete.
    func action(continuous: Bool) -> Action {
        continuous && self == .natural ? .pan : .zoom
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
