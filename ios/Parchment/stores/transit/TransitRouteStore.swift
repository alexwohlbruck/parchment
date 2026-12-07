import Observation

/// The open line page's overlay, which the map draws while the page is showing (15c). One page draws at a time.
@Observable
final class TransitRouteStore {
    static let shared = TransitRouteStore()

    private(set) var overlay: TransitRouteOverlay?

    func show(_ overlay: TransitRouteOverlay?) {
        if self.overlay != overlay { self.overlay = overlay }
    }

    /// Clears the overlay only while it is still this page's, so a page pushed over it keeps its own.
    func clear(key: String) {
        if overlay?.key == key { overlay = nil }
    }
}
