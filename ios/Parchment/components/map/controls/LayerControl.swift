import SwiftUI

/// Opens the layer selector over whatever sheet is showing.
struct LayerControl: View {
    var body: some View {
        MapControlButton(label: String(localized: "layers.title"), systemImage: "square.3.layers.3d") {
            MapStore.shared.isLayerSelectorOpen = true
        }
    }
}
