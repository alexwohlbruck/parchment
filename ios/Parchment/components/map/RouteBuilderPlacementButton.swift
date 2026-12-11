import SwiftUI

/// The route builder's Add point while touch is placing, above the content sheet.
struct RouteBuilderPlacementButton: View {
    private let store = RouteBuilderStore.shared

    var body: some View {
        MapPlacementButton(shown: store.isActive && store.placementMode == .crosshair) { store.addAtCrosshair() }
    }
}
