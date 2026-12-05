import SwiftUI

struct MapView: View {
    var controlsVisible: Bool

    private let map = MapStore.shared

    var body: some View {
        MapCanvas()
            .ignoresSafeArea()
            .overlay {
                MapControls()
                    .opacity(showsControls ? 1 : 0)
                    .allowsHitTesting(showsControls)
                    .animation(.smooth, value: showsControls)
            }
            .onGeometryChange(for: CGFloat.self) { $0.frame(in: .global).maxY } action: { bottom in
                map.screenHeight = bottom
            }
    }

    private var showsControls: Bool { controlsVisible && !map.isCoveredPastHalf }
}
