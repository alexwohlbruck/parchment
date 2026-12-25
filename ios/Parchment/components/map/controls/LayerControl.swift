import SwiftUI

/// Opens the layer selector: over whatever sheet is showing on phones, as a popover from the button on the wide
/// layout, as Maps on iPad presents its map modes.
struct LayerControl: View {
    @Environment(\.layoutMode) private var layout
    @Environment(MapStore.self) private var map
    @Environment(WindowScope.self) private var scope
    var grouped = false

    var body: some View {
        @Bindable var map = map
        let button = MapControlButton(label: String(localized: "layers.title"), systemImage: "square.3.layers.3d", grouped: grouped) {
            map.isLayerSelectorOpen = true
        }
        if layout.usesCard {
            button.popover(isPresented: $map.isLayerSelectorOpen, arrowEdge: .trailing) {
                // A popover opened as the window appears (a restored or launch state) misses the window's objects.
                LayerSelector()
                    .windowScope(scope)
                    .frame(idealWidth: 400, idealHeight: 640)
                    .presentationCompactAdaptation(.sheet)
            }
        } else {
            button
        }
    }
}
