import CoreGraphics
import Observation

/// What the app asks of the map engine, so the engine can be swapped behind `MapCanvas`.
protocol MapEngine: AnyObject {
    func resetNorth()
    func locate()
    func setBottomPadding(_ padding: CGFloat)
}

@Observable
final class MapStore {
    static let shared = MapStore()

    var bearing: Double = 0
    var isFollowingUser = false
    var isLayerSelectorOpen = MapStore.opensLayerSelector
    /// The content sheet's top edge in screen points, while it is open.
    var contentSheetTop: CGFloat? {
        didSet { engine?.setBottomPadding(bottomPadding) }
    }
    var screenHeight: CGFloat = 0

    var isRotated: Bool { abs(bearing) > 0.5 }

    /// MapLibre Native draws no globe yet: the globe setting still renders a flat map, so this stays false
    /// until it does, and then becomes `PlanView.globeRendersAt`.
    var isGlobeRendering: Bool { false }

    /// How much of the screen the content sheet covers.
    var contentSheetCover: CGFloat {
        guard let contentSheetTop else { return 0 }
        return max(screenHeight - contentSheetTop, 0)
    }

    /// The map's bottom padding follows the content sheet up to half the screen.
    var bottomPadding: CGFloat { min(contentSheetCover, screenHeight / 2) }

    /// Past half the screen the map is being read, not navigated, so its controls step aside.
    var isCoveredPastHalf: Bool { contentSheetCover > screenHeight / 2 }

    @ObservationIgnored weak var engine: MapEngine?

    /// Where the map opens.
    var initialCamera: MapCamera {
        #if DEBUG
        if let camera = LaunchOptions.camera { return camera }
        #endif
        return .default
    }

    private static var opensLayerSelector: Bool {
        #if DEBUG
        LaunchOptions.layers != nil
        #else
        false
        #endif
    }

    func resetNorth() { engine?.resetNorth() }
    func locate() { engine?.locate() }
}
