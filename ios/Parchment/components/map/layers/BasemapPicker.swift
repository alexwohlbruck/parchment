import ParchmentKit
import SwiftUI

/// Three equal tiles, an icon over a name, the selected one tinted with the primary colour. The same pattern as
/// Maps' own map-mode picker.
struct BasemapPicker: View {
    @Binding var selection: Basemap
    /// Hybrid and Aerial need imagery.
    let imageryAvailable: Bool

    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    /// At accessibility sizes the tiles stack, each an icon beside its name, so no name breaks mid-word.
    var body: some View {
        if dynamicTypeSize.isAccessibilitySize {
            VStack(spacing: 8) {
                ForEach(Basemap.allCases, id: \.self) { tile($0) }
            }
        } else {
            Grid(horizontalSpacing: 8) {
                GridRow {
                    ForEach(Basemap.allCases, id: \.self) { tile($0) }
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
            let stack = dynamicTypeSize.isAccessibilitySize ? AnyLayout(HStackLayout(spacing: 12)) : AnyLayout(VStackLayout(spacing: 6))
            stack {
                Image(systemName: basemap.systemImage)
                    .scaledFont(17, relativeTo: .body)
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
