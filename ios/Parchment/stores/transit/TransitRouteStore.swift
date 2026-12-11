import Observation

/// The open line page's overlay, which the map draws while the page is showing (15c). One page draws at a time.
@Observable
final class TransitRouteStore {
    static var shared: TransitRouteStore { WindowRegistry.shared.active.transitRoute }

    private(set) var overlay: TransitRouteOverlay?
    /// The live vehicles drawn with it (15d).
    private(set) var vehicles: TransitVehicleDrawing?
    /// The Transit layer's own ribbon is drawing the open line (15g), so the plain overlay's line and stops stand down.
    private(set) var isDrawnByNetwork = false
    /// What a tap on one of the drawn vehicles does, set by the page drawing them.
    @ObservationIgnored private(set) var onVehicleTap: ((String) -> Void)?

    func setDrawnByNetwork(_ drawn: Bool) {
        if isDrawnByNetwork != drawn { isDrawnByNetwork = drawn }
    }

    func show(_ overlay: TransitRouteOverlay?) {
        if self.overlay != overlay { self.overlay = overlay }
    }

    func show(vehicles: TransitVehicleDrawing?, key: String, onTap: @escaping (String) -> Void) {
        guard overlay?.key == key else { return }
        onVehicleTap = onTap
        if self.vehicles != vehicles { self.vehicles = vehicles }
    }

    /// Clears the overlay only while it is still this page's, so a page pushed over it keeps its own.
    func clear(key: String) {
        guard overlay?.key == key else { return }
        overlay = nil
        vehicles = nil
        onVehicleTap = nil
    }
}
