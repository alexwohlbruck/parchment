import SwiftUI

/// Opens the library's layers until the Layers feature brings its own picker.
struct LayerControl: View {
    var body: some View {
        MapControlButton(label: String(localized: "layers.title"), systemImage: "square.3.layers.3d") {
            Router.shared.push(.library(tab: .layers))
        }
    }
}
