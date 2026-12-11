import SwiftUI

/// The route builder's Add point while touch is placing, above the content sheet.
struct RouteBuilderPlacementButton: View {
    private let store = RouteBuilderStore.shared
    private let map = MapStore.shared

    var body: some View {
        Group {
            if shown {
                PlacementButton(title: "measure.addPoint", bottomCover: map.screenHeight - map.visibleArea.maxY) { store.addAtCrosshair() }
            }
        }
        .animation(.smooth, value: shown)
    }

    private var shown: Bool { store.isActive && store.placementMode == .crosshair && !map.isMapMostlyHidden }
}
