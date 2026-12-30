import ParchmentKit
import SwiftUI

/// Three equal tiles, an icon over a name, the selected one accent-filled as a selected chip is. The same pattern as
/// Maps' own map-mode picker.
struct BasemapPicker: View {
    @Binding var selection: Basemap
    /// Hybrid and Aerial need imagery.
    let imageryAvailable: Bool

    var body: some View {
        HStack(spacing: 8) {
            ForEach(Basemap.allCases, id: \.self) { tile($0) }
        }
    }

    private func tile(_ basemap: Basemap) -> some View {
        let isSelected = basemap == selection
        return Button {
            if !isSelected { selection = basemap }
        } label: {
            ActionTile(prominent: isSelected) {
                Image(systemName: basemap.systemImage).font(.body.weight(.semibold))
            } label: {
                Text(verbatim: basemap.name)
            }
        }
        .buttonStyle(.plain)
        .disabled(basemap != .standard && !imageryAvailable)
        .accessibilityLabel(Text(verbatim: t("layers.selector.switchBasemap", ["name": basemap.name])))
        .accessibilityAddTraits(isSelected ? [.isSelected] : [])
    }
}

private extension Basemap {
    var name: String {
        switch self {
        case .standard: String(localized: "layers.selector.basemaps.standard")
        case .hybrid: String(localized: "layers.selector.basemaps.hybrid")
        case .satellite: String(localized: "layers.selector.basemaps.aerial")
        }
    }

    var systemImage: String {
        switch self {
        case .standard: "map"
        case .hybrid: "square.2.layers.3d"
        case .satellite: "globe.americas.fill"
        }
    }
}
