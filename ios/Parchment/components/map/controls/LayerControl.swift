import SwiftUI

/// Opens the layer selector: over whatever sheet is showing on phones, as a popover from the button on the wide
/// layout, as Maps on iPad presents its map modes.
struct LayerControl: View {
    @Environment(\.layoutMode) private var layout
    @Environment(MapStore.self) private var map

    var body: some View {
        @Bindable var map = map
        let button = MapControlButton(label: String(localized: "layers.title"), systemImage: "square.3.layers.3d") {
            map.isLayerSelectorOpen = true
        }
        if layout.usesCard {
            button.popover(isPresented: $map.isLayerSelectorOpen, arrowEdge: .trailing) {
                LayerSelector()
                    .frame(idealWidth: 400, idealHeight: 640)
                    .presentationCompactAdaptation(.sheet)
            }
        } else {
            button
        }
    }
}
