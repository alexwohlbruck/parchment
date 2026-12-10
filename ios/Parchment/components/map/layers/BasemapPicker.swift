import ParchmentKit
import SwiftUI

/// Three equal tiles, an icon over a name, the selected one tinted with the primary colour. The same pattern as
/// Maps' own map-mode picker.
struct BasemapPicker: View {
    @Binding var selection: Basemap
    /// Hybrid and Aerial need imagery.
    let imageryAvailable: Bool

    var body: some View {
        Grid(horizontalSpacing: 8) {
            GridRow {
                ForEach(Basemap.allCases, id: \.self) { basemap in
                    tile(basemap)
                }
            }
        }
    }

    private func tile(_ basemap: Basemap) -> some View {
        let isSelected = basemap == selection
        let shape = RoundedRectangle(cornerRadius: 12, style: .continuous)
        return Button {
            if !isSelected { selection = basemap }
        } label: {
            VStack(spacing: 6) {
                Image(systemName: basemap.systemImage)
                    .font(.system(size: 17))
                Text(basemap.name)
                    .font(.caption.weight(.medium))
            }
            .frame(maxWidth: .infinity, minHeight: 64)
            .background(isSelected ? Theme.primary.opacity(0.12) : Color(.secondarySystemGroupedBackground), in: shape)
            .overlay {
                shape.strokeBorder(isSelected ? Theme.primary.opacity(0.5) : .clear, lineWidth: 1)
            }
            .foregroundStyle(isSelected ? Theme.primary : .primary)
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
