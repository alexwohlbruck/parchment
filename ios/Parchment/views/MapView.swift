import SwiftUI

struct MapView: View {
    var chromeVisible: Bool

    var body: some View {
        MapCanvas()
            .ignoresSafeArea()
            .overlay {
                MapControls()
                    .opacity(chromeVisible ? 1 : 0)
                    .allowsHitTesting(chromeVisible)
                    .animation(.smooth, value: chromeVisible)
            }
    }
}
